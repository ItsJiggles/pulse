package cfd.teddynunyah.pulse.overlay;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.input.InputManager;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.media.AudioAttributes;
import android.os.Build;
import android.os.CombinedVibration;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class PulseOverlay {

    private static final String ACTION_USB_PERMISSION = "cfd.teddynunyah.pulse.OVERLAY_USB_PERMISSION";
    private static final int MICROSOFT_VENDOR_ID = 0x045E;

    private static final int TARGET_PHONE = 0;
    private static final int TARGET_CONTROLLER = 1;
    private static final int TARGET_BOTH = 2;

    private static final int COLOR_BG = 0xEE140E1D;
    private static final int COLOR_SURFACE = 0xFF221930;
    private static final int COLOR_PRIMARY = 0xFFFF4D8D;
    private static final int COLOR_SECONDARY = 0xFF9B6BFF;
    private static final int COLOR_TEXT = 0xFFF6F1FA;
    private static final int COLOR_SUBTEXT = 0xFFB3A6C4;
    private static final int COLOR_OUTLINE = 0xFF423458;

    private static final class Pattern {
        final String name;
        final long[] timings;
        final int[] amplitudes;
        final boolean isRandom;

        Pattern(String name, long[] timings, int[] amplitudes, boolean isRandom) {
            this.name = name;
            this.timings = timings;
            this.amplitudes = amplitudes;
            this.isRandom = isRandom;
        }
    }

    private static final Pattern[] PATTERNS = new Pattern[]{
            new Pattern("Steady", new long[]{1000, 1000}, new int[]{255, 255}, false),
            new Pattern("Pulse", new long[]{280, 160}, new int[]{255, 0}, false),
            buildWavePattern(),
            new Pattern("Heartbeat", new long[]{130, 90, 170, 460}, new int[]{255, 0, 190, 0}, false),
            buildEscalationPattern(),
            new Pattern("Tease", new long[]{90, 120, 90, 120, 260, 420}, new int[]{170, 0, 210, 0, 255, 0}, false),
            new Pattern("Tremor", new long[]{45, 35, 45, 35, 60, 35}, new int[]{200, 70, 240, 80, 255, 60}, false),
            new Pattern("Cascade", new long[]{200, 200, 200, 200, 200, 260}, new int[]{75, 125, 175, 220, 255, 0}, false),
            new Pattern("Thunder", new long[]{180, 180, 260, 120, 90, 110, 240, 320}, new int[]{90, 150, 255, 130, 255, 90, 180, 0}, false),
            new Pattern("Wild", new long[]{150, 90, 220, 140, 110, 80, 260, 200}, new int[]{160, 0, 240, 90, 255, 0, 200, 110}, true)
    };

    private static PulseOverlay instance;

    private final WeakReference<Activity> activityRef;
    private final Context appContext;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService usbExecutor = Executors.newSingleThreadExecutor();
    private final Random random = new Random();

    private final Vibrator phoneVibrator;
    private final UsbManager usbManager;
    private final InputManager inputManager;

    private FrameLayout rootOverlay;
    private TextView fabView;
    private LinearLayout panelView;
    private TextView powerBtn;
    private TextView usbActionBtn;
    private TextView statusText;
    private TextView intensityLabel;
    private TextView speedLabel;
    private final TextView[] targetChips = new TextView[3];
    private final List<TextView> patternChips = new ArrayList<>();

    private boolean isRunning = false;
    private boolean isPanelOpen = false;
    private int selectedPatternIndex = 0;
    private int outputTarget = TARGET_PHONE;
    private float intensity = 0.85f;
    private float speed = 1.0f;

    // USB Xbox state
    private UsbDevice usbXboxDevice = null;
    private UsbDeviceConnection usbConnection = null;
    private UsbInterface usbInterface = null;
    private UsbEndpoint usbOutEndpoint = null;
    private boolean usbHasPermission = false;
    private byte gipSeq = 0;
    private volatile int patternRunToken = 0;

    private final BroadcastReceiver usbReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            refreshControllers();
            updateUi();
        }
    };

    private final InputManager.InputDeviceListener inputListener = new InputManager.InputDeviceListener() {
        @Override
        public void onInputDeviceAdded(int deviceId) {
            refreshControllers();
            updateUi();
        }

        @Override
        public void onInputDeviceRemoved(int deviceId) {
            refreshControllers();
            updateUi();
        }

        @Override
        public void onInputDeviceChanged(int deviceId) {
            refreshControllers();
            updateUi();
        }
    };

    public static void attach(final Activity activity) {
        if (activity == null) return;
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                if (activity.isFinishing()) return;
                if (instance != null && instance.activityRef.get() == activity) return;
                if (instance != null) {
                    instance.destroy();
                }
                instance = new PulseOverlay(activity);
                instance.mount(activity);
            }
        });
    }

    public static void detach(Activity activity) {
        if (instance != null && (activity == null || instance.activityRef.get() == activity)) {
            instance.destroy();
            instance = null;
        }
    }

    private PulseOverlay(Activity activity) {
        this.activityRef = new WeakReference<>(activity);
        this.appContext = activity.getApplicationContext();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            VibratorManager vm = (VibratorManager) appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            this.phoneVibrator = vm != null ? vm.getDefaultVibrator() : null;
        } else {
            this.phoneVibrator = (Vibrator) appContext.getSystemService(Context.VIBRATOR_SERVICE);
        }
        this.usbManager = (UsbManager) appContext.getSystemService(Context.USB_SERVICE);
        this.inputManager = (InputManager) appContext.getSystemService(Context.INPUT_SERVICE);

        IntentFilter filter = new IntentFilter();
        filter.addAction(ACTION_USB_PERMISSION);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.registerReceiver(usbReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            appContext.registerReceiver(usbReceiver, filter);
        }
        if (inputManager != null) {
            inputManager.registerInputDeviceListener(inputListener, mainHandler);
        }
        refreshControllers();
    }

    private void mount(Activity activity) {
        View decor = activity.getWindow().getDecorView();
        if (!(decor instanceof ViewGroup)) return;
        ViewGroup parent = (ViewGroup) decor;

        rootOverlay = new FrameLayout(activity);
        rootOverlay.setClickable(false);
        rootOverlay.setFocusable(false);

        buildFab(activity);
        buildPanel(activity);

        FrameLayout.LayoutParams fabParams = new FrameLayout.LayoutParams(dp(activity, 52), dp(activity, 52));
        fabParams.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        fabParams.rightMargin = dp(activity, 14);
        rootOverlay.addView(fabView, fabParams);

        FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        panelParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        panelParams.leftMargin = dp(activity, 12);
        panelParams.rightMargin = dp(activity, 12);
        panelParams.bottomMargin = dp(activity, 72);
        panelView.setVisibility(View.GONE);
        rootOverlay.addView(panelView, panelParams);

        parent.addView(rootOverlay, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        updateUi();
    }

    private void buildFab(final Activity activity) {
        fabView = new TextView(activity);
        fabView.setText("P");
        fabView.setTextColor(Color.WHITE);
        fabView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        fabView.setTypeface(Typeface.DEFAULT_BOLD);
        fabView.setGravity(Gravity.CENTER);
        fabView.setElevation(dp(activity, 8));
        fabView.setBackground(makeFabDrawable(false));

        fabView.setOnTouchListener(new View.OnTouchListener() {
            private float downX, downY, startTx, startTy;
            private boolean dragged = false;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getRawX();
                        downY = event.getRawY();
                        startTx = v.getTranslationX();
                        startTy = v.getTranslationY();
                        dragged = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getRawX() - downX;
                        float dy = event.getRawY() - downY;
                        if (Math.abs(dx) > 10 || Math.abs(dy) > 10) {
                            dragged = true;
                        }
                        if (dragged) {
                            v.setTranslationX(startTx + dx);
                            v.setTranslationY(startTy + dy);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!dragged) {
                            isPanelOpen = !isPanelOpen;
                            panelView.setVisibility(isPanelOpen ? View.VISIBLE : View.GONE);
                            if (isPanelOpen) {
                                refreshControllers();
                                updateUi();
                            }
                        }
                        return true;
                }
                return false;
            }
        });
    }

    private void buildPanel(final Activity activity) {
        panelView = new LinearLayout(activity);
        panelView.setOrientation(LinearLayout.VERTICAL);
        panelView.setElevation(dp(activity, 12));
        int pad = dp(activity, 14);
        panelView.setPadding(pad, pad, pad, pad);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(COLOR_BG);
        bg.setCornerRadius(dp(activity, 20));
        bg.setStroke(dp(activity, 1), 0x66FF4D8D);
        panelView.setBackground(bg);

        // Header row
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        TextView title = new TextView(activity);
        title.setText("PULSE");
        title.setTextColor(COLOR_TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        titleCol.addView(title);

        statusText = new TextView(activity);
        statusText.setTextColor(COLOR_SUBTEXT);
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        titleCol.addView(statusText);
        header.addView(titleCol, titleParams);

        usbActionBtn = makeChip(activity, "Grant USB", false);
        usbActionBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (usbXboxDevice != null && !usbHasPermission) {
                    requestUsbPermission();
                } else {
                    testController();
                }
            }
        });
        LinearLayout.LayoutParams usbBtnParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        usbBtnParams.rightMargin = dp(activity, 8);
        header.addView(usbActionBtn, usbBtnParams);

        TextView closeBtn = new TextView(activity);
        closeBtn.setText("✕");
        closeBtn.setTextColor(COLOR_SUBTEXT);
        closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        closeBtn.setPadding(dp(activity, 8), dp(activity, 4), dp(activity, 4), dp(activity, 4));
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                isPanelOpen = false;
                panelView.setVisibility(View.GONE);
            }
        });
        header.addView(closeBtn);
        panelView.addView(header);

        // Power + Target row
        LinearLayout controlRow = new LinearLayout(activity);
        controlRow.setOrientation(LinearLayout.HORIZONTAL);
        controlRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams controlParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        controlParams.topMargin = dp(activity, 10);

        powerBtn = new TextView(activity);
        powerBtn.setGravity(Gravity.CENTER);
        powerBtn.setTextColor(Color.WHITE);
        powerBtn.setTypeface(Typeface.DEFAULT_BOLD);
        powerBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        powerBtn.setPadding(dp(activity, 18), dp(activity, 10), dp(activity, 18), dp(activity, 10));
        powerBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                togglePower();
            }
        });
        LinearLayout.LayoutParams pwrParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pwrParams.rightMargin = dp(activity, 8);
        controlRow.addView(powerBtn, pwrParams);

        String[] targetLabels = {"Phone", "Xbox", "Both"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView chip = makeChip(activity, targetLabels[i], false);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    outputTarget = idx;
                    if (isRunning) {
                        restartPlayback();
                    }
                    updateUi();
                }
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i < 2) cp.rightMargin = dp(activity, 6);
            controlRow.addView(chip, cp);
            targetChips[i] = chip;
        }
        panelView.addView(controlRow, controlParams);

        // Patterns horizontal scroller
        HorizontalScrollView scroll = new HorizontalScrollView(activity);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scrollParams.topMargin = dp(activity, 10);

        LinearLayout patternRow = new LinearLayout(activity);
        patternRow.setOrientation(LinearLayout.HORIZONTAL);
        patternChips.clear();
        for (int i = 0; i < PATTERNS.length; i++) {
            final int idx = i;
            TextView chip = makeChip(activity, PATTERNS[i].name, i == selectedPatternIndex);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectedPatternIndex = idx;
                    if (isRunning) {
                        restartPlayback();
                    }
                    updateUi();
                }
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cp.rightMargin = dp(activity, 6);
            patternRow.addView(chip, cp);
            patternChips.add(chip);
        }
        scroll.addView(patternRow);
        panelView.addView(scroll, scrollParams);

        // Intensity slider
        intensityLabel = new TextView(activity);
        intensityLabel.setTextColor(COLOR_SUBTEXT);
        intensityLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams ilParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilParams.topMargin = dp(activity, 10);
        panelView.addView(intensityLabel, ilParams);

        SeekBar intensitySeek = new SeekBar(activity);
        intensitySeek.setMax(95);
        intensitySeek.setProgress(Math.round((intensity - 0.05f) * 100f));
        intensitySeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                intensity = (progress + 5) / 100f;
                intensityLabel.setText("Intensity: " + Math.round(intensity * 100f) + "%");
                if (fromUser && isRunning) restartPlayback();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        panelView.addView(intensitySeek);

        // Speed slider
        speedLabel = new TextView(activity);
        speedLabel.setTextColor(COLOR_SUBTEXT);
        speedLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        panelView.addView(speedLabel);

        SeekBar speedSeek = new SeekBar(activity);
        speedSeek.setMax(20);
        speedSeek.setProgress(Math.round((speed - 0.5f) * 10f));
        speedSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                speed = 0.5f + (progress / 10f);
                speedLabel.setText(String.format("Speed: %.1fx", speed));
                if (fromUser && isRunning) restartPlayback();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        panelView.addView(speedSeek);
    }

    private void togglePower() {
        isRunning = !isRunning;
        if (isRunning) {
            if (usbXboxDevice != null && !usbHasPermission && outputTarget != TARGET_PHONE) {
                requestUsbPermission();
            }
            restartPlayback();
        } else {
            stopAll();
        }
        updateUi();
    }

    private void restartPlayback() {
        stopAll();
        final int token = ++patternRunToken;
        final Pattern pattern = PATTERNS[selectedPatternIndex];
        final float curIntensity = intensity;
        final float curSpeed = speed;

        boolean usePhone = (outputTarget == TARGET_PHONE || outputTarget == TARGET_BOTH);
        boolean useController = (outputTarget == TARGET_CONTROLLER || outputTarget == TARGET_BOTH);

        if (usePhone && phoneVibrator != null && phoneVibrator.hasVibrator()) {
            long[] timings = scaleTimings(pattern.isRandom ? genRandomTimings() : pattern.timings, curSpeed);
            int[] amps = pattern.isRandom ? genRandomAmps(timings.length) : pattern.amplitudes;
            VibrationEffect eff = buildEffect(timings, amps, curIntensity, phoneVibrator.hasAmplitudeControl());
            vibratePhone(eff);
        }

        if (useController) {
            // Standard InputDevice vibrator fallback
            if (inputManager != null) {
                for (int id : inputManager.getInputDeviceIds()) {
                    InputDevice dev = InputDevice.getDevice(id);
                    if (dev == null || dev.isVirtual()) continue;
                    if (!isGameInput(dev)) continue;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        VibratorManager vm = dev.getVibratorManager();
                        if (vm.getVibratorIds().length > 0 || vm.getDefaultVibrator().hasVibrator()) {
                            long[] timings = scaleTimings(pattern.timings, curSpeed);
                            VibrationEffect eff = buildEffect(timings, pattern.amplitudes, curIntensity,
                                    vm.getDefaultVibrator().hasAmplitudeControl());
                            vm.vibrate(CombinedVibration.createParallel(eff));
                        }
                    }
                }
            }

            // Direct USB-C Xbox GIP 4-motor driver
            if (usbXboxDevice != null && usbHasPermission) {
                usbExecutor.execute(new Runnable() {
                    @Override
                    public void run() {
                        if (!ensureUsbOpen()) return;
                        while (patternRunToken == token && isRunning) {
                            long[] rawT = pattern.isRandom ? genRandomTimings() : pattern.timings;
                            int[] rawA = pattern.isRandom ? genRandomAmps(rawT.length) : pattern.amplitudes;
                            for (int i = 0; i < rawT.length && patternRunToken == token && isRunning; i++) {
                                long dur = Math.max(20L, Math.round(rawT[i] / curSpeed));
                                int a = rawA[i];
                                int lvl = a <= 0 ? 0 : Math.max(1, Math.min(100, Math.round((a / 255f) * curIntensity * 100f)));
                                sendGipRumble(lvl, lvl, Math.round(lvl * 0.7f), Math.round(lvl * 0.7f));
                                try {
                                    Thread.sleep(dur);
                                } catch (InterruptedException ignored) {
                                    break;
                                }
                            }
                        }
                        sendGipRumble(0, 0, 0, 0);
                    }
                });
            }
        }
    }

    private void testController() {
        if (usbXboxDevice == null || !usbHasPermission) return;
        usbExecutor.execute(new Runnable() {
            @Override
            public void run() {
                if (!ensureUsbOpen()) return;
                sendGipRumble(100, 100, 100, 100);
                try {
                    Thread.sleep(320L);
                } catch (InterruptedException ignored) {}
                sendGipRumble(0, 0, 0, 0);
            }
        });
    }

    private void stopAll() {
        patternRunToken++;
        if (phoneVibrator != null) {
            try {
                phoneVibrator.cancel();
            } catch (SecurityException ignored) {}
        }
        if (inputManager != null) {
            for (int id : inputManager.getInputDeviceIds()) {
                InputDevice dev = InputDevice.getDevice(id);
                if (dev == null || dev.isVirtual() || !isGameInput(dev)) continue;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    dev.getVibratorManager().cancel();
                } else {
                    dev.getVibrator().cancel();
                }
            }
        }
        usbExecutor.execute(new Runnable() {
            @Override
            public void run() {
                sendGipRumble(0, 0, 0, 0);
            }
        });
    }

    private void refreshControllers() {
        UsbDevice found = null;
        if (usbManager != null) {
            for (UsbDevice dev : usbManager.getDeviceList().values()) {
                if (dev.getVendorId() == MICROSOFT_VENDOR_ID && findGipInterface(dev) != null) {
                    found = dev;
                    break;
                }
            }
        }
        boolean hadUsb = usbXboxDevice != null;
        usbXboxDevice = found;
        if (found == null) {
            usbHasPermission = false;
            closeUsb();
        } else {
            usbHasPermission = usbManager.hasPermission(found);
            if (!usbHasPermission) {
                closeUsb();
            } else if (!hadUsb && outputTarget == TARGET_PHONE) {
                outputTarget = TARGET_BOTH;
            }
        }
    }

    private void requestUsbPermission() {
        if (usbXboxDevice == null || usbManager == null) return;
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            flags |= PendingIntent.FLAG_MUTABLE;
        }
        Intent intent = new Intent(ACTION_USB_PERMISSION).setPackage(appContext.getPackageName());
        PendingIntent pi = PendingIntent.getBroadcast(appContext, 0, intent, flags);
        usbManager.requestPermission(usbXboxDevice, pi);
    }

    private UsbInterface findGipInterface(UsbDevice device) {
        for (int i = 0; i < device.getInterfaceCount(); i++) {
            UsbInterface iface = device.getInterface(i);
            if (iface.getInterfaceClass() == UsbConstants.USB_CLASS_VENDOR_SPEC
                    && iface.getInterfaceSubclass() == 71
                    && iface.getInterfaceProtocol() == 208) {
                for (int e = 0; e < iface.getEndpointCount(); e++) {
                    if (iface.getEndpoint(e).getDirection() == UsbConstants.USB_DIR_OUT) {
                        return iface;
                    }
                }
            }
        }
        return null;
    }

    private synchronized boolean ensureUsbOpen() {
        if (usbConnection != null && usbOutEndpoint != null) return true;
        if (usbXboxDevice == null || usbManager == null) return false;
        UsbInterface iface = findGipInterface(usbXboxDevice);
        if (iface == null) return false;
        UsbEndpoint ep = null;
        for (int e = 0; e < iface.getEndpointCount(); e++) {
            UsbEndpoint candidate = iface.getEndpoint(e);
            if (candidate.getDirection() == UsbConstants.USB_DIR_OUT) {
                ep = candidate;
                break;
            }
        }
        if (ep == null) return false;
        UsbDeviceConnection conn = usbManager.openDevice(usbXboxDevice);
        if (conn == null) return false;
        if (!conn.claimInterface(iface, true)) {
            conn.close();
            return false;
        }
        usbConnection = conn;
        usbInterface = iface;
        usbOutEndpoint = ep;
        return true;
    }

    private synchronized void closeUsb() {
        try {
            if (usbInterface != null && usbConnection != null) {
                usbConnection.releaseInterface(usbInterface);
            }
        } catch (Throwable ignored) {}
        try {
            if (usbConnection != null) {
                usbConnection.close();
            }
        } catch (Throwable ignored) {}
        usbConnection = null;
        usbInterface = null;
        usbOutEndpoint = null;
    }

    private synchronized void sendGipRumble(int strong, int weak, int lt, int rt) {
        if (usbConnection == null || usbOutEndpoint == null) return;
        byte[] packet = new byte[]{
                0x09, 0x00, gipSeq++, 0x09, 0x00, 0x0F,
                (byte) clamp(lt, 0, 100),
                (byte) clamp(rt, 0, 100),
                (byte) clamp(strong, 0, 100),
                (byte) clamp(weak, 0, 100),
                (byte) 0xFF, 0x00, (byte) 0xEB
        };
        usbConnection.bulkTransfer(usbOutEndpoint, packet, packet.length, 100);
    }

    private void updateUi() {
        if (fabView != null) {
            fabView.setBackground(makeFabDrawable(isRunning));
        }
        if (powerBtn != null) {
            powerBtn.setText(isRunning ? "STOP" : "START");
            GradientDrawable pb = new GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    isRunning ? new int[]{COLOR_PRIMARY, COLOR_SECONDARY} : new int[]{COLOR_SURFACE, COLOR_SURFACE}
            );
            pb.setCornerRadius(dp(appContext, 12));
            if (!isRunning) pb.setStroke(dp(appContext, 1), COLOR_PRIMARY);
            powerBtn.setBackground(pb);
        }
        if (statusText != null) {
            if (usbXboxDevice != null && !usbHasPermission) {
                statusText.setText("Xbox USB-C detected · Tap Grant USB");
                statusText.setTextColor(COLOR_PRIMARY);
            } else if (usbXboxDevice != null) {
                statusText.setText("Xbox USB-C ready · 4 motors");
                statusText.setTextColor(COLOR_PRIMARY);
            } else {
                statusText.setText(isRunning ? "Active · " + PATTERNS[selectedPatternIndex].name : "Plug Xbox controller via USB-C");
                statusText.setTextColor(isRunning ? COLOR_PRIMARY : COLOR_SUBTEXT);
            }
        }
        if (usbActionBtn != null) {
            if (usbXboxDevice != null) {
                usbActionBtn.setVisibility(View.VISIBLE);
                usbActionBtn.setText(usbHasPermission ? "Test" : "Grant USB");
                styleChip(usbActionBtn, !usbHasPermission);
            } else {
                usbActionBtn.setVisibility(View.GONE);
            }
        }
        for (int i = 0; i < 3; i++) {
            if (targetChips[i] != null) styleChip(targetChips[i], i == outputTarget);
        }
        for (int i = 0; i < patternChips.size(); i++) {
            styleChip(patternChips.get(i), i == selectedPatternIndex);
        }
        if (intensityLabel != null) {
            intensityLabel.setText("Intensity: " + Math.round(intensity * 100f) + "%");
        }
        if (speedLabel != null) {
            speedLabel.setText(String.format("Speed: %.1fx", speed));
        }
    }

    private void vibratePhone(VibrationEffect effect) {
        if (phoneVibrator == null) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                VibrationAttributes attrs = new VibrationAttributes.Builder()
                        .setUsage(VibrationAttributes.USAGE_ALARM)
                        .build();
                phoneVibrator.vibrate(effect, attrs);
            } else {
                AudioAttributes audioAttrs = new AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .build();
                phoneVibrator.vibrate(effect, audioAttrs);
            }
        } catch (SecurityException ignored) {
            // Host app lacks android.permission.VIBRATE; Xbox USB-C GIP still works.
        }
    }

    private VibrationEffect buildEffect(long[] timings, int[] amps, float intensity, boolean hasAmp) {
        if (hasAmp) {
            int[] scaled = new int[amps.length];
            for (int i = 0; i < amps.length; i++) {
                scaled[i] = amps[i] <= 0 ? 0 : clamp(Math.round(amps[i] * intensity), 1, 255);
            }
            return VibrationEffect.createWaveform(timings, scaled, 0);
        } else {
            long[] withDelay = new long[timings.length + 1];
            withDelay[0] = 0L;
            System.arraycopy(timings, 0, withDelay, 1, timings.length);
            return VibrationEffect.createWaveform(withDelay, 1);
        }
    }

    private long[] scaleTimings(long[] raw, float speed) {
        long[] out = new long[raw.length];
        for (int i = 0; i < raw.length; i++) {
            out[i] = Math.max(18L, Math.round(raw[i] / speed));
        }
        return out;
    }

    private long[] genRandomTimings() {
        long[] t = new long[14];
        for (int i = 0; i < t.length; i++) {
            t[i] = 80 + random.nextInt(240);
        }
        return t;
    }

    private int[] genRandomAmps(int count) {
        int[] a = new int[count];
        for (int i = 0; i < count; i++) {
            a[i] = (i % 4 == 3 && random.nextFloat() < 0.55f) ? 0 : (110 + random.nextInt(146));
        }
        return a;
    }

    private boolean isGameInput(InputDevice dev) {
        int s = dev.getSources();
        return (s & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (s & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
    }

    private TextView makeChip(Context ctx, String label, boolean selected) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setGravity(Gravity.CENTER);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setPadding(dp(ctx, 12), dp(ctx, 7), dp(ctx, 12), dp(ctx, 7));
        styleChip(tv, selected);
        return tv;
    }

    private void styleChip(TextView tv, boolean selected) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(appContext, 10));
        if (selected) {
            d.setColor(0x44FF4D8D);
            d.setStroke(dp(appContext, 1), COLOR_PRIMARY);
            tv.setTextColor(COLOR_PRIMARY);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
        } else {
            d.setColor(COLOR_SURFACE);
            d.setStroke(dp(appContext, 1), COLOR_OUTLINE);
            tv.setTextColor(COLOR_TEXT);
            tv.setTypeface(Typeface.DEFAULT);
        }
        tv.setBackground(d);
    }

    private GradientDrawable makeFabDrawable(boolean active) {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                active ? new int[]{COLOR_PRIMARY, COLOR_SECONDARY} : new int[]{0xDD251D31, 0xDD140E1D}
        );
        d.setShape(GradientDrawable.OVAL);
        d.setStroke(dp(appContext, 2), active ? Color.WHITE : COLOR_PRIMARY);
        return d;
    }

    private void destroy() {
        isRunning = false;
        stopAll();
        closeUsb();
        try {
            appContext.unregisterReceiver(usbReceiver);
        } catch (Throwable ignored) {}
        if (inputManager != null) {
            inputManager.unregisterInputDeviceListener(inputListener);
        }
        usbExecutor.shutdownNow();
        if (rootOverlay != null && rootOverlay.getParent() instanceof ViewGroup) {
            ((ViewGroup) rootOverlay.getParent()).removeView(rootOverlay);
        }
    }

    private static Pattern buildWavePattern() {
        int steps = 16;
        long[] t = new long[steps];
        int[] a = new int[steps];
        for (int i = 0; i < steps; i++) {
            t[i] = 80L;
            double sine = (Math.sin((i / (double) steps) * 2.0 * Math.PI - Math.PI / 2.0) + 1.0) / 2.0;
            a[i] = clamp((int) Math.round(45 + sine * 210), 0, 255);
        }
        return new Pattern("Wave", t, a, false);
    }

    private static Pattern buildEscalationPattern() {
        int steps = 12;
        long[] t = new long[steps];
        int[] a = new int[steps];
        for (int i = 0; i < steps; i++) {
            t[i] = (i == steps - 2) ? 320L : ((i == steps - 1) ? 260L : 120L);
            a[i] = (i == steps - 1) ? 0 : clamp(60 + (i * 195 / (steps - 2)), 0, 255);
        }
        return new Pattern("Climb", t, a, false);
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static int dp(Context ctx, int value) {
        return Math.round(value * ctx.getResources().getDisplayMetrics().density);
    }
}
