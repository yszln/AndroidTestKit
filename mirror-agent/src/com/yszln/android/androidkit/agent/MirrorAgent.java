package com.yszln.android.androidkit.agent;

import android.content.ClipData;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.IInterface;
import android.os.Looper;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Lightweight on-device mirroring & input control agent launched via {@code app_process} (shell UID 2000).
 * Captures the primary display via DisplayManager/SurfaceControl VirtualDisplay + ImageReader (with screencap fallback)
 * and injects low-latency touch, scroll, key, clipboard, rotation, and status-bar events.
 */
public final class MirrorAgent {

    public static final int MAGIC_HEADER = 0x414B4D31; // "AKM1"
    private static final String SHELL_PACKAGE = "com.android.shell";

    // Outgoing packet types (Device -> Desktop)
    public static final byte PACKET_FRAME = 1;
    public static final byte PACKET_CLIPBOARD = 2;
    public static final byte PACKET_WARNING = 3;

    // Warning codes
    public static final int WARN_INJECT_PERMISSION_DENIED = 1;
    public static final int WARN_CAPTURE_FALLBACK = 2;

    // Incoming command types (Desktop -> Device)
    public static final byte CMD_TOUCH = 1;
    public static final byte CMD_KEY = 2;
    public static final byte CMD_SCROLL = 3;
    public static final byte CMD_SET_CLIPBOARD = 4;
    public static final byte CMD_GET_CLIPBOARD = 5;
    public static final byte CMD_STATUS_BAR = 6;
    public static final byte CMD_ROTATE = 7;
    public static final byte CMD_VIDEO_CONFIG = 8;
    public static final byte CMD_SCREEN_POWER = 9;
    public static final byte CMD_PING_REFRESH = 10;

    private final AtomicBoolean running = new AtomicBoolean(true);
    private final AtomicBoolean injectWarningSent = new AtomicBoolean(false);
    private final AtomicInteger framesSent = new AtomicInteger(0);

    private volatile int maxDimension;
    private volatile int jpegQuality;
    private volatile int maxFps;

    private volatile int currentLogicalWidth = 1080;
    private volatile int currentLogicalHeight = 2400;
    private volatile int currentRotation = 0;
    private volatile int currentLayerStack = 0;
    private volatile boolean configDirty = false;

    private long lastTouchDownTime = 0L;
    private final MotionEvent.PointerProperties[] touchProps = new MotionEvent.PointerProperties[1];
    private final MotionEvent.PointerCoords[] touchCoords = new MotionEvent.PointerCoords[1];
    private final MotionEvent.PointerProperties[] scrollProps = new MotionEvent.PointerProperties[1];
    private final MotionEvent.PointerCoords[] scrollCoords = new MotionEvent.PointerCoords[1];

    private Object inputManagerInstance;
    private Method injectInputEventMethod;
    private Method setDisplayIdMethod;

    private DataOutputStream dataOut;
    private final Object writeLock = new Object();

    // Reusable capture pipeline objects (confined to captureHandler thread)
    private HandlerThread captureThread;
    private Handler captureHandler;
    private ImageReader imageReader;
    private VirtualDisplay virtualDisplay;
    private IBinder surfaceControlDisplayToken;
    private Bitmap paddedBitmap;
    private Bitmap cleanBitmap;
    private Canvas cleanCanvas;
    private final ByteArrayOutputStream jpegBuffer = new ByteArrayOutputStream(65536);
    private byte[] lastJpegFrame;
    private int lastStreamWidth;
    private int lastStreamHeight;
    private long lastFrameSentUptimeMs = 0L;
    private boolean usingScreencapFallback = false;

    private MirrorAgent(int maxDimension, int jpegQuality, int maxFps) {
        this.maxDimension = clamp(maxDimension, 360, 1920);
        this.jpegQuality = clamp(jpegQuality, 35, 95);
        this.maxFps = clamp(maxFps, 10, 60);

        touchProps[0] = new MotionEvent.PointerProperties();
        touchProps[0].id = 0;
        touchProps[0].toolType = MotionEvent.TOOL_TYPE_FINGER;
        touchCoords[0] = new MotionEvent.PointerCoords();

        scrollProps[0] = new MotionEvent.PointerProperties();
        scrollProps[0].id = 0;
        scrollProps[0].toolType = MotionEvent.TOOL_TYPE_MOUSE;
        scrollCoords[0] = new MotionEvent.PointerCoords();

        initInputReflection();
    }

    public static void main(String[] args) {
        try {
            if (Looper.getMainLooper() == null) {
                Looper.prepareMainLooper();
            }
        } catch (Throwable ignored) {
        }

        String socketName = args.length > 0 ? args[0] : "akit_mirror_default";
        int maxDim = args.length > 1 ? parseIntSafe(args[1], 720) : 720;
        int quality = args.length > 2 ? parseIntSafe(args[2], 75) : 75;
        int fps = args.length > 3 ? parseIntSafe(args[3], 35) : 35;

        MirrorAgent agent = new MirrorAgent(maxDim, quality, fps);
        agent.runServer(socketName);
        System.exit(0);
    }

    private void runServer(String socketName) {
        LocalServerSocket serverSocket = null;
        LocalSocket clientSocket = null;
        try {
            serverSocket = new LocalServerSocket(socketName);
            final LocalServerSocket serverRef = serverSocket;

            // Watchdog in case desktop client never connects
            Thread acceptWatchdog = new Thread(() -> {
                try {
                    Thread.sleep(12_000L);
                    if (dataOut == null) {
                        try {
                            serverRef.close();
                        } catch (Throwable ignored) {
                        }
                    }
                } catch (InterruptedException ignored) {
                }
            }, "akit-watchdog");
            acceptWatchdog.setDaemon(true);
            acceptWatchdog.start();

            System.out.println("AKIT_AGENT_READY:" + socketName);
            System.out.flush();

            clientSocket = serverSocket.accept();
            try {
                serverSocket.close();
            } catch (Throwable ignored) {
            }

            DataInputStream dataIn = new DataInputStream(new BufferedInputStream(clientSocket.getInputStream(), 16384));
            dataOut = new DataOutputStream(new BufferedOutputStream(clientSocket.getOutputStream(), 131072));

            synchronized (writeLock) {
                dataOut.writeInt(MAGIC_HEADER);
                dataOut.writeInt(Build.VERSION.SDK_INT);
                dataOut.flush();
            }

            startCapturePipeline();
            readCommandsLoop(dataIn);
        } catch (EOFException ignored) {
            // Normal client disconnect
        } catch (Throwable t) {
            System.err.println("AKIT_AGENT_ERR:" + t.getMessage());
        } finally {
            running.set(false);
            teardownCapturePipeline();
            if (clientSocket != null) {
                try {
                    clientSocket.close();
                } catch (Throwable ignored) {
                }
            }
            if (serverSocket != null) {
                try {
                    serverSocket.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private void startCapturePipeline() {
        refreshDisplayMetrics();
        captureThread = new HandlerThread("akit-capture");
        captureThread.start();
        captureHandler = new Handler(captureThread.getLooper());

        captureHandler.post(() -> {
            setupVirtualDisplayLocked();
            scheduleMonitorTick(260L);
        });
    }

    private void scheduleMonitorTick(long delayMs) {
        Handler h = captureHandler;
        if (h == null || !running.get()) return;
        h.postDelayed(() -> {
            if (!running.get()) return;
            boolean changed = refreshDisplayMetrics();
            if (changed || configDirty) {
                configDirty = false;
                if (!usingScreencapFallback) {
                    setupVirtualDisplayLocked();
                }
            }
            // If display is completely static on initial connect, emit one initial frame via screencap
            if (framesSent.get() == 0 && !usingScreencapFallback) {
                captureSingleFrameViaScreencap();
            }
            scheduleMonitorTick(300L);
        }, delayMs);
    }

    private void setupVirtualDisplayLocked() {
        releaseVirtualDisplayOnly();

        int physW = Math.max(240, currentLogicalWidth);
        int physH = Math.max(240, currentLogicalHeight);
        int[] scaled = computeScaledSize(physW, physH, maxDimension);
        int streamW = scaled[0];
        int streamH = scaled[1];

        paddedBitmap = null;
        cleanBitmap = null;
        cleanCanvas = null;

        imageReader = ImageReader.newInstance(streamW, streamH, PixelFormat.RGBA_8888, 2);
        imageReader.setOnImageAvailableListener(reader -> {
            if (!running.get()) return;
            Image image = null;
            try {
                image = reader.acquireLatestImage();
                if (image == null) return;

                long now = SystemClock.uptimeMillis();
                long minIntervalMs = Math.max(12L, 1000L / Math.max(10, maxFps));
                if (now - lastFrameSentUptimeMs < minIntervalMs) {
                    return;
                }

                Image.Plane[] planes = image.getPlanes();
                if (planes == null || planes.length == 0) return;
                ByteBuffer buf = planes[0].getBuffer();
                if (buf == null) return;

                int pixelStride = planes[0].getPixelStride();
                int rowStride = planes[0].getRowStride();
                int rowPadding = rowStride - pixelStride * streamW;
                int bufferWidth = streamW + Math.max(0, rowPadding / Math.max(1, pixelStride));

                if (paddedBitmap == null || paddedBitmap.getWidth() != bufferWidth || paddedBitmap.getHeight() != streamH) {
                    paddedBitmap = Bitmap.createBitmap(bufferWidth, streamH, Bitmap.Config.ARGB_8888);
                }
                buf.rewind();
                paddedBitmap.copyPixelsFromBuffer(buf);

                Bitmap targetBitmap;
                if (bufferWidth == streamW) {
                    targetBitmap = paddedBitmap;
                } else {
                    if (cleanBitmap == null || cleanBitmap.getWidth() != streamW || cleanBitmap.getHeight() != streamH) {
                        cleanBitmap = Bitmap.createBitmap(streamW, streamH, Bitmap.Config.ARGB_8888);
                        cleanCanvas = new Canvas(cleanBitmap);
                    }
                    cleanCanvas.drawBitmap(paddedBitmap, 0f, 0f, null);
                    targetBitmap = cleanBitmap;
                }

                encodeAndSendBitmap(targetBitmap, streamW, streamH);
            } catch (Throwable ignored) {
            } finally {
                if (image != null) {
                    try {
                        image.close();
                    } catch (Throwable ignored) {
                    }
                }
            }
        }, captureHandler);

        Surface surface = imageReader.getSurface();
        if (tryCreateDisplayManagerVirtualDisplay(streamW, streamH, surface)) {
            usingScreencapFallback = false;
            return;
        }
        if (tryCreateSurfaceControlDisplay(physW, physH, streamW, streamH, surface)) {
            usingScreencapFallback = false;
            return;
        }

        // Fallback to continuous screencap loop if VirtualDisplay APIs are restricted on this ROM
        usingScreencapFallback = true;
        releaseVirtualDisplayOnly();
        sendWarningPacket(WARN_CAPTURE_FALLBACK, "当前系统限制了 VirtualDisplay，已自动切换至兼容帧采集模式");
        startScreencapFallbackLoop();
    }

    private boolean tryCreateDisplayManagerVirtualDisplay(int width, int height, Surface surface) {
        if (Build.VERSION.SDK_INT < 29) return false;
        try {
            Class<?> dmClass = Class.forName("android.hardware.display.DisplayManager");
            Method createVd = dmClass.getMethod(
                    "createVirtualDisplay",
                    String.class, int.class, int.class, int.class, Surface.class
            );
            virtualDisplay = (VirtualDisplay) createVd.invoke(null, "akit-mirror", width, height, 0, surface);
            return virtualDisplay != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean tryCreateSurfaceControlDisplay(int physW, int physH, int streamW, int streamH, Surface surface) {
        try {
            Class<?> scClass = Class.forName("android.view.SurfaceControl");
            boolean secure = Build.VERSION.SDK_INT < 30
                    || (Build.VERSION.SDK_INT == 30 && !"S".equals(Build.VERSION.CODENAME));
            Method createDisplay = scClass.getMethod("createDisplay", String.class, boolean.class);
            Method openTx = scClass.getMethod("openTransaction");
            Method closeTx = scClass.getMethod("closeTransaction");
            Method setSurface = scClass.getMethod("setDisplaySurface", IBinder.class, Surface.class);
            Method setProj = scClass.getMethod("setDisplayProjection", IBinder.class, int.class, Rect.class, Rect.class);
            Method setStack = scClass.getMethod("setDisplayLayerStack", IBinder.class, int.class);

            IBinder token = (IBinder) createDisplay.invoke(null, "akit-mirror", secure);
            if (token == null) return false;

            openTx.invoke(null);
            try {
                setSurface.invoke(null, token, surface);
                setProj.invoke(null, token, 0, new Rect(0, 0, physW, physH), new Rect(0, 0, streamW, streamH));
                setStack.invoke(null, token, currentLayerStack);
            } finally {
                closeTx.invoke(null);
            }
            surfaceControlDisplayToken = token;
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void startScreencapFallbackLoop() {
        Thread fallbackThread = new Thread(() -> {
            while (running.get() && usingScreencapFallback) {
                long start = SystemClock.uptimeMillis();
                captureSingleFrameViaScreencap();
                long elapsed = SystemClock.uptimeMillis() - start;
                long sleepMs = Math.max(15L, 90L - elapsed);
                try {
                    Thread.sleep(sleepMs);
                } catch (InterruptedException e) {
                    break;
                }
            }
        }, "akit-screencap-fallback");
        fallbackThread.setDaemon(true);
        fallbackThread.start();
    }

    private void captureSingleFrameViaScreencap() {
        Process proc = null;
        try {
            proc = new ProcessBuilder("/system/bin/screencap", "-p").start();
            Bitmap raw = BitmapFactory.decodeStream(proc.getInputStream());
            proc.waitFor();
            if (raw == null) return;

            int rawW = raw.getWidth();
            int rawH = raw.getHeight();
            if (rawW > 0 && rawH > 0) {
                currentLogicalWidth = rawW;
                currentLogicalHeight = rawH;
            }
            int[] scaled = computeScaledSize(rawW, rawH, maxDimension);
            Bitmap scaledBmp = (scaled[0] == rawW && scaled[1] == rawH)
                    ? raw
                    : Bitmap.createScaledBitmap(raw, scaled[0], scaled[1], true);
            encodeAndSendBitmap(scaledBmp, scaled[0], scaled[1]);
            if (scaledBmp != raw) {
                scaledBmp.recycle();
            }
            raw.recycle();
        } catch (Throwable ignored) {
        } finally {
            if (proc != null) {
                try {
                    proc.destroy();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private void encodeAndSendBitmap(Bitmap bitmap, int streamW, int streamH) throws IOException {
        jpegBuffer.reset();
        bitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, jpegBuffer);
        byte[] jpegBytes = jpegBuffer.toByteArray();
        if (jpegBytes.length == 0) return;

        lastJpegFrame = jpegBytes;
        lastStreamWidth = streamW;
        lastStreamHeight = streamH;
        lastFrameSentUptimeMs = SystemClock.uptimeMillis();
        framesSent.incrementAndGet();

        writeFramePacket(currentLogicalWidth, currentLogicalHeight, streamW, streamH, currentRotation, jpegBytes);
    }

    private void resendLastFrameOrCapture() {
        Handler h = captureHandler;
        if (h == null) return;
        h.post(() -> {
            byte[] cached = lastJpegFrame;
            if (cached != null && cached.length > 0) {
                try {
                    writeFramePacket(currentLogicalWidth, currentLogicalHeight, lastStreamWidth, lastStreamHeight, currentRotation, cached);
                    return;
                } catch (IOException ignored) {
                }
            }
            captureSingleFrameViaScreencap();
        });
    }

    private void writeFramePacket(int logicalW, int logicalH, int streamW, int streamH, int rotation, byte[] jpegBytes) throws IOException {
        synchronized (writeLock) {
            if (dataOut == null || !running.get()) return;
            dataOut.writeByte(PACKET_FRAME);
            dataOut.writeInt(logicalW);
            dataOut.writeInt(logicalH);
            dataOut.writeInt(streamW);
            dataOut.writeInt(streamH);
            dataOut.writeInt(rotation);
            dataOut.writeInt(jpegBytes.length);
            dataOut.write(jpegBytes);
            dataOut.flush();
        }
    }

    private void sendClipboardPacket(String text) {
        if (text == null) return;
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        synchronized (writeLock) {
            try {
                if (dataOut == null || !running.get()) return;
                dataOut.writeByte(PACKET_CLIPBOARD);
                dataOut.writeInt(bytes.length);
                dataOut.write(bytes);
                dataOut.flush();
            } catch (IOException ignored) {
            }
        }
    }

    private void sendWarningPacket(int code, String message) {
        byte[] bytes = message.getBytes(StandardCharsets.UTF_8);
        synchronized (writeLock) {
            try {
                if (dataOut == null || !running.get()) return;
                dataOut.writeByte(PACKET_WARNING);
                dataOut.writeInt(code);
                dataOut.writeInt(bytes.length);
                dataOut.write(bytes);
                dataOut.flush();
            } catch (IOException ignored) {
            }
        }
    }

    private void releaseVirtualDisplayOnly() {
        if (imageReader != null) {
            try {
                imageReader.setOnImageAvailableListener(null, null);
                imageReader.close();
            } catch (Throwable ignored) {
            }
            imageReader = null;
        }
        if (virtualDisplay != null) {
            try {
                virtualDisplay.release();
            } catch (Throwable ignored) {
            }
            virtualDisplay = null;
        }
        if (surfaceControlDisplayToken != null) {
            try {
                Class<?> scClass = Class.forName("android.view.SurfaceControl");
                Method destroy = scClass.getMethod("destroyDisplay", IBinder.class);
                destroy.invoke(null, surfaceControlDisplayToken);
            } catch (Throwable ignored) {
            }
            surfaceControlDisplayToken = null;
        }
    }

    private void teardownCapturePipeline() {
        releaseVirtualDisplayOnly();
        if (captureThread != null) {
            try {
                captureThread.quitSafely();
            } catch (Throwable ignored) {
            }
            captureThread = null;
        }
    }

    private boolean refreshDisplayMetrics() {
        try {
            Class<?> dmgClass = Class.forName("android.hardware.display.DisplayManagerGlobal");
            Object dmg = dmgClass.getMethod("getInstance").invoke(null);
            Object info = dmgClass.getMethod("getDisplayInfo", int.class).invoke(dmg, 0);
            if (info == null) return false;

            Class<?> infoClass = info.getClass();
            int w = infoClass.getField("logicalWidth").getInt(info);
            int h = infoClass.getField("logicalHeight").getInt(info);
            int rot = infoClass.getField("rotation").getInt(info);
            int stack = infoClass.getField("layerStack").getInt(info);

            if (w <= 0 || h <= 0) return false;
            boolean changed = (w != currentLogicalWidth || h != currentLogicalHeight || rot != currentRotation);
            currentLogicalWidth = w;
            currentLogicalHeight = h;
            currentRotation = rot;
            currentLayerStack = stack;
            return changed;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void readCommandsLoop(DataInputStream in) throws IOException {
        while (running.get()) {
            byte cmd = in.readByte();
            switch (cmd) {
                case CMD_TOUCH: {
                    int action = in.readByte() & 0xFF;
                    float normX = in.readFloat();
                    float normY = in.readFloat();
                    handleTouch(action, normX, normY);
                    break;
                }
                case CMD_KEY: {
                    int action = in.readByte() & 0xFF;
                    int keyCode = in.readInt();
                    int metaState = in.readInt();
                    handleKey(action, keyCode, metaState);
                    break;
                }
                case CMD_SCROLL: {
                    float normX = in.readFloat();
                    float normY = in.readFloat();
                    float hScroll = in.readFloat();
                    float vScroll = in.readFloat();
                    handleScroll(normX, normY, hScroll, vScroll);
                    break;
                }
                case CMD_SET_CLIPBOARD: {
                    boolean paste = in.readBoolean();
                    int len = in.readInt();
                    if (len >= 0 && len <= 1024 * 1024) {
                        byte[] buf = new byte[len];
                        in.readFully(buf);
                        String text = new String(buf, StandardCharsets.UTF_8);
                        setDeviceClipboard(text);
                        if (paste) {
                            SystemClock.sleep(25L);
                            injectKeyClick(KeyEvent.KEYCODE_PASTE, 0);
                        }
                    }
                    break;
                }
                case CMD_GET_CLIPBOARD: {
                    String clip = getDeviceClipboard();
                    if (clip != null) {
                        sendClipboardPacket(clip);
                    }
                    break;
                }
                case CMD_STATUS_BAR: {
                    int mode = in.readByte() & 0xFF;
                    handleStatusBar(mode);
                    break;
                }
                case CMD_ROTATE: {
                    int mode = in.readByte() & 0xFF;
                    handleRotate(mode);
                    break;
                }
                case CMD_VIDEO_CONFIG: {
                    int newMaxDim = in.readInt();
                    int newQuality = in.readInt();
                    int newFps = in.readInt();
                    this.maxDimension = clamp(newMaxDim, 360, 1920);
                    this.jpegQuality = clamp(newQuality, 35, 95);
                    this.maxFps = clamp(newFps, 10, 60);
                    this.configDirty = true;
                    break;
                }
                case CMD_SCREEN_POWER: {
                    int powerMode = in.readByte() & 0xFF;
                    handleScreenPower(powerMode);
                    break;
                }
                case CMD_PING_REFRESH: {
                    resendLastFrameOrCapture();
                    break;
                }
                default:
                    break;
            }
        }
    }

    private void initInputReflection() {
        // Android 14+ uses InputManagerGlobal; earlier versions use InputManager
        String[] candidates = {
                "android.hardware.input.InputManagerGlobal",
                "android.hardware.input.InputManager"
        };
        for (String clsName : candidates) {
            try {
                Class<?> cls = Class.forName(clsName);
                Object instance = cls.getMethod("getInstance").invoke(null);
                Method inject = cls.getMethod("injectInputEvent", InputEvent.class, int.class);
                if (instance != null) {
                    this.inputManagerInstance = instance;
                    this.injectInputEventMethod = inject;
                    break;
                }
            } catch (Throwable ignored) {
            }
        }
        try {
            setDisplayIdMethod = InputEvent.class.getMethod("setDisplayId", int.class);
        } catch (Throwable ignored) {
        }
    }

    private void injectEvent(InputEvent event) {
        if (inputManagerInstance == null || injectInputEventMethod == null) return;
        try {
            if (setDisplayIdMethod != null) {
                setDisplayIdMethod.invoke(event, 0);
            }
        } catch (Throwable ignored) {
        }
        try {
            injectInputEventMethod.invoke(inputManagerInstance, event, 0);
        } catch (Throwable t) {
            Throwable cause = t.getCause() != null ? t.getCause() : t;
            String msg = String.valueOf(cause.getMessage());
            if ((cause instanceof SecurityException || msg.contains("INJECT_EVENTS")) && injectWarningSent.compareAndSet(false, true)) {
                sendWarningPacket(
                        WARN_INJECT_PERMISSION_DENIED,
                        "手机系统拦截了模拟触控权限：小米/澎湃OS请在手机「开发者选项」开启「USB调试（安全设置）」，vivo/OPPO请开启「允许通过USB模拟点击/禁止权限监控」"
                );
            }
        }
    }

    private void handleTouch(int action, float normX, float normY) {
        float clampedX = Math.max(0f, Math.min(1f, normX));
        float clampedY = Math.max(0f, Math.min(1f, normY));
        float x = clampedX * currentLogicalWidth;
        float y = clampedY * currentLogicalHeight;

        long now = SystemClock.uptimeMillis();
        if (action == MotionEvent.ACTION_DOWN || lastTouchDownTime == 0L) {
            lastTouchDownTime = now;
        }

        touchCoords[0].clear();
        touchCoords[0].x = x;
        touchCoords[0].y = y;
        touchCoords[0].pressure = (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) ? 0f : 1f;
        touchCoords[0].size = 1f;

        MotionEvent event = MotionEvent.obtain(
                lastTouchDownTime,
                now,
                action,
                1,
                touchProps,
                touchCoords,
                0,
                0,
                1f,
                1f,
                0,
                0,
                InputDevice.SOURCE_TOUCHSCREEN,
                0
        );
        injectEvent(event);
        event.recycle();

        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            lastTouchDownTime = 0L;
        }
    }

    private void handleScroll(float normX, float normY, float hScroll, float vScroll) {
        float x = Math.max(0f, Math.min(1f, normX)) * currentLogicalWidth;
        float y = Math.max(0f, Math.min(1f, normY)) * currentLogicalHeight;
        long now = SystemClock.uptimeMillis();

        scrollCoords[0].clear();
        scrollCoords[0].x = x;
        scrollCoords[0].y = y;
        scrollCoords[0].setAxisValue(MotionEvent.AXIS_HSCROLL, hScroll);
        scrollCoords[0].setAxisValue(MotionEvent.AXIS_VSCROLL, vScroll);

        MotionEvent event = MotionEvent.obtain(
                now,
                now,
                MotionEvent.ACTION_SCROLL,
                1,
                scrollProps,
                scrollCoords,
                0,
                0,
                1f,
                1f,
                0,
                0,
                InputDevice.SOURCE_MOUSE,
                0
        );
        injectEvent(event);
        event.recycle();
    }

    private void handleKey(int action, int keyCode, int metaState) {
        if (action == 2) {
            injectKeyClick(keyCode, metaState);
        } else {
            long now = SystemClock.uptimeMillis();
            KeyEvent ev = new KeyEvent(now, now, action, keyCode, 0, metaState, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD);
            injectEvent(ev);
        }
    }

    private void injectKeyClick(int keyCode, int metaState) {
        long now = SystemClock.uptimeMillis();
        injectEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, metaState, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD));
        injectEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0, metaState, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD));
    }

    private void setDeviceClipboard(String text) {
        try {
            IInterface clipboard = getServiceInterface("clipboard", "android.content.IClipboard$Stub");
            if (clipboard == null) return;
            ClipData clip = ClipData.newPlainText("AndroidKit", text);
            for (Method m : clipboard.getClass().getMethods()) {
                if (!"setPrimaryClip".equals(m.getName())) continue;
                Class<?>[] params = m.getParameterTypes();
                if (params.length == 2 && params[0] == ClipData.class && params[1] == String.class) {
                    m.invoke(clipboard, clip, SHELL_PACKAGE);
                    return;
                } else if (params.length == 3 && params[0] == ClipData.class && params[1] == String.class && params[2] == int.class) {
                    m.invoke(clipboard, clip, SHELL_PACKAGE, 0);
                    return;
                } else if (params.length == 4 && params[0] == ClipData.class && params[1] == String.class && params[2] == String.class && params[3] == int.class) {
                    m.invoke(clipboard, clip, SHELL_PACKAGE, null, 0);
                    return;
                } else if (params.length == 5 && params[0] == ClipData.class && params[1] == String.class && params[2] == String.class && params[3] == int.class && params[4] == int.class) {
                    m.invoke(clipboard, clip, SHELL_PACKAGE, null, 0, 0);
                    return;
                } else if (params.length == 6 && params[0] == ClipData.class) {
                    m.invoke(clipboard, clip, SHELL_PACKAGE, null, 0, 0, true);
                    return;
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private String getDeviceClipboard() {
        try {
            IInterface clipboard = getServiceInterface("clipboard", "android.content.IClipboard$Stub");
            if (clipboard == null) return null;
            ClipData clip = null;
            for (Method m : clipboard.getClass().getMethods()) {
                if (!"getPrimaryClip".equals(m.getName())) continue;
                Class<?>[] params = m.getParameterTypes();
                if (params.length == 1 && params[0] == String.class) {
                    clip = (ClipData) m.invoke(clipboard, SHELL_PACKAGE);
                    break;
                } else if (params.length == 2 && params[0] == String.class && params[1] == int.class) {
                    clip = (ClipData) m.invoke(clipboard, SHELL_PACKAGE, 0);
                    break;
                } else if (params.length == 3 && params[0] == String.class && params[1] == String.class && params[2] == int.class) {
                    clip = (ClipData) m.invoke(clipboard, SHELL_PACKAGE, null, 0);
                    break;
                } else if (params.length == 4 && params[0] == String.class && params[1] == String.class && params[2] == int.class && params[3] == int.class) {
                    clip = (ClipData) m.invoke(clipboard, SHELL_PACKAGE, null, 0, 0);
                    break;
                } else if (params.length == 5 && params[0] == String.class) {
                    clip = (ClipData) m.invoke(clipboard, SHELL_PACKAGE, null, 0, 0, null);
                    break;
                }
            }
            if (clip != null && clip.getItemCount() > 0 && clip.getItemAt(0).getText() != null) {
                return clip.getItemAt(0).getText().toString();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void handleStatusBar(int mode) {
        try {
            IInterface statusBar = getServiceInterface("statusbar", "com.android.internal.statusbar.IStatusBarService$Stub");
            if (statusBar == null) return;
            if (mode == 1) {
                statusBar.getClass().getMethod("expandNotificationsPanel").invoke(statusBar);
            } else if (mode == 2) {
                for (Method m : statusBar.getClass().getMethods()) {
                    if ("expandSettingsPanel".equals(m.getName())) {
                        if (m.getParameterTypes().length == 0) {
                            m.invoke(statusBar);
                        } else if (m.getParameterTypes().length == 1) {
                            m.invoke(statusBar, new Object[]{null});
                        }
                        return;
                    }
                }
            } else {
                statusBar.getClass().getMethod("collapsePanels").invoke(statusBar);
            }
        } catch (Throwable ignored) {
        }
    }

    private void handleRotate(int mode) {
        try {
            IInterface wm = getServiceInterface("window", "android.view.IWindowManager$Stub");
            if (wm == null) return;
            if (mode == 1) {
                for (Method m : wm.getClass().getMethods()) {
                    if ("thawRotation".equals(m.getName())) {
                        if (m.getParameterTypes().length == 0) m.invoke(wm);
                        else if (m.getParameterTypes().length == 1) m.invoke(wm, SHELL_PACKAGE);
                        return;
                    }
                }
            } else {
                int nextRot = (currentRotation + 1) % 4;
                for (Method m : wm.getClass().getMethods()) {
                    if ("freezeRotation".equals(m.getName())) {
                        if (m.getParameterTypes().length == 1) {
                            m.invoke(wm, nextRot);
                            return;
                        } else if (m.getParameterTypes().length == 2) {
                            m.invoke(wm, nextRot, SHELL_PACKAGE);
                            return;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private void handleScreenPower(int mode) {
        try {
            Class<?> scClass = Class.forName("android.view.SurfaceControl");
            IBinder token = null;
            try {
                token = (IBinder) scClass.getMethod("getInternalDisplayToken").invoke(null);
            } catch (Throwable ignored) {
            }
            if (token == null) {
                try {
                    token = (IBinder) scClass.getMethod("getBuiltInDisplay", int.class).invoke(null, 0);
                } catch (Throwable ignored) {
                }
            }
            if (token != null) {
                scClass.getMethod("setDisplayPowerMode", IBinder.class, int.class).invoke(null, token, mode);
                return;
            }
        } catch (Throwable ignored) {
        }
        // Fallback if SurfaceControl physical display token is restricted on Android 14+
        injectKeyClick(mode == 0 ? KeyEvent.KEYCODE_SLEEP : KeyEvent.KEYCODE_WAKEUP, 0);
    }

    private IInterface getServiceInterface(String serviceName, String stubClassName) {
        try {
            Class<?> smClass = Class.forName("android.os.ServiceManager");
            IBinder binder = (IBinder) smClass.getMethod("getService", String.class).invoke(null, serviceName);
            if (binder == null) return null;
            Class<?> stubClass = Class.forName(stubClassName);
            return (IInterface) stubClass.getMethod("asInterface", IBinder.class).invoke(null, binder);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int[] computeScaledSize(int width, int height, int maxDim) {
        int major = Math.max(width, height);
        if (major <= maxDim) {
            return new int[]{alignEven(width), alignEven(height)};
        }
        double scale = (double) maxDim / (double) major;
        int sw = alignEven((int) Math.round(width * scale));
        int sh = alignEven((int) Math.round(height * scale));
        return new int[]{Math.max(128, sw), Math.max(128, sh)};
    }

    private static int alignEven(int val) {
        return (val & ~1);
    }

    private static int clamp(int val, int min, int max) {
        return Math.max(min, Math.min(max, val));
    }

    private static int parseIntSafe(String raw, int fallback) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (Throwable ignored) {
            return fallback;
        }
    }
}
