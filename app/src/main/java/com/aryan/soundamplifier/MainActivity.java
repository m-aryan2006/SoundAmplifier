
package com.aryan.soundamplifier;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int REQUEST_MIC = 101;

    private static final int PHONE_RATE = 44100;
    private static final int BLUETOOTH_RATE = 16000;

    private static final int INPUT_PHONE = 0;
    private static final int INPUT_BLUETOOTH = 1;

    private TextView statusText;
    private TextView gainLabel;
    private TextView recordingTimer;
    private TextView folderText;
    private TextView recordingState;
    private TextView inputSourceText;

    private SeekBar gainSlider;

    private Button startButton;
    private Button stopButton;
    private Button recordButton;
    private Button pauseButton;
    private Button saveButton;
    private Button phoneMicButton;
    private Button bluetoothMicButton;

    private LinearLayout recordingsList;

    private AudioRecord audioRecord;
    private AudioTrack audioTrack;
    private AudioManager audioManager;
    private Thread audioThread;
    private MediaPlayer mediaPlayer;

    private volatile boolean isRunning = false;
    private volatile boolean isRecording = false;
    private volatile boolean isPaused = false;

    private volatile float currentGain = 1f;

    private volatile int selectedInput = INPUT_PHONE;
    private volatile int activeSampleRate = PHONE_RATE;

    private final Object recordingLock = new Object();

    private WavWriter originalWriter;
    private WavWriter amplifiedWriter;

    private File recordingFolder;

    private long recordingStart;
    private long pausedTime;
    private long pauseStarted;

    private boolean receiverRegistered = false;
    private boolean waitingForBluetooth = false;
    private boolean bluetoothRouteActive = false;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable bluetoothTimeout = new Runnable() {
        @Override
        public void run() {
            if (!waitingForBluetooth) {
                return;
            }

            waitingForBluetooth = false;

            stopBluetoothRoute();

            startButton.setEnabled(true);
            statusText.setText("BLUETOOTH CONNECTION FAILED");

            Toast.makeText(
                    MainActivity.this,
                    "Bluetooth microphone did not connect. Check your earbuds and try again.",
                    Toast.LENGTH_LONG
            ).show();
        }
    };

    private final Runnable timerRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isRecording) {
                return;
            }

            long elapsed;

            if (isPaused) {
                elapsed = pauseStarted - recordingStart - pausedTime;
            } else {
                elapsed = System.currentTimeMillis()
                        - recordingStart - pausedTime;
            }

            long seconds = Math.max(0, elapsed / 1000);

            recordingTimer.setText(String.format(
                    Locale.US,
                    "%02d:%02d",
                    seconds / 60,
                    seconds % 60
            ));

            handler.postDelayed(this, 500);
        }
    };

    private final BroadcastReceiver scoReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {

            if (!AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED.equals(
                    intent.getAction())) {
                return;
            }

            int state = intent.getIntExtra(
                    AudioManager.EXTRA_SCO_AUDIO_STATE,
                    AudioManager.SCO_AUDIO_STATE_ERROR
            );

            if (state == AudioManager.SCO_AUDIO_STATE_CONNECTED) {

                if (waitingForBluetooth) {
                    waitingForBluetooth = false;
                    bluetoothRouteActive = true;

                    handler.removeCallbacks(bluetoothTimeout);

                    try {
                        configureBluetoothSpeakerRoute();

                        statusText.setText(
                                "BLUETOOTH MIC → PHONE SPEAKER"
                        );

                        startAudioEngine();

                    } catch (Exception e) {
                        stopBluetoothRoute();

                        startButton.setEnabled(true);

                        Toast.makeText(
                                MainActivity.this,
                                "Bluetooth audio routing failed: "
                                        + e.getMessage(),
                                Toast.LENGTH_LONG
                        ).show();
                    }
                }

            } else if (state == AudioManager.SCO_AUDIO_STATE_DISCONNECTED) {

                if (isRunning &&
                        selectedInput == INPUT_BLUETOOTH &&
                        bluetoothRouteActive) {

                    handler.post(() -> {
                        Toast.makeText(
                                MainActivity.this,
                                "Bluetooth microphone disconnected.",
                                Toast.LENGTH_LONG
                        ).show();

                        stopAmplifier();
                    });
                }
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_main);

        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);

        statusText = findViewById(R.id.statusText);
        gainLabel = findViewById(R.id.gainLabel);
        recordingTimer = findViewById(R.id.recordingTimer);

        folderText = findViewById(R.id.folderText);
        recordingState = findViewById(R.id.recordingState);
        inputSourceText = findViewById(R.id.inputSourceText);

        gainSlider = findViewById(R.id.gainSlider);

        startButton = findViewById(R.id.startButton);
        stopButton = findViewById(R.id.stopButton);

        recordButton = findViewById(R.id.recordButton);
        pauseButton = findViewById(R.id.pauseRecordButton);
        saveButton = findViewById(R.id.saveRecordButton);

        phoneMicButton = findViewById(R.id.phoneMicButton);
        bluetoothMicButton = findViewById(R.id.bluetoothMicButton);

        recordingsList = findViewById(R.id.recordingsList);

        gainSlider.setMax(9);
        gainSlider.setProgress(0);

        gainSlider.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {

                    @Override
                    public void onProgressChanged(
                            SeekBar seekBar,
                            int progress,
                            boolean fromUser) {

                        currentGain = progress + 1;

                        gainLabel.setText(
                                "AMPLIFICATION  •  " + (progress + 1) + "x"
                        );
                    }

                    @Override
                    public void onStartTrackingTouch(SeekBar seekBar) {}

                    @Override
                    public void onStopTrackingTouch(SeekBar seekBar) {}
                }
        );

        startButton.setOnClickListener(v -> checkPermissionAndStart());
        stopButton.setOnClickListener(v -> stopAmplifier());

        recordButton.setOnClickListener(v -> startRecording());
        pauseButton.setOnClickListener(v -> togglePause());
        saveButton.setOnClickListener(v -> finishRecording(true));

        phoneMicButton.setOnClickListener(
                v -> selectInput(INPUT_PHONE)
        );

        bluetoothMicButton.setOnClickListener(
                v -> selectInput(INPUT_BLUETOOTH)
        );

        stopButton.setEnabled(false);
        recordButton.setEnabled(false);
        pauseButton.setEnabled(false);
        saveButton.setEnabled(false);

        updateInputSelection();

        registerScoReceiver();

        setupRecordingFolder();
        refreshRecordings();
    }

    private void registerScoReceiver() {

        IntentFilter filter = new IntentFilter(
                AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED
        );

        registerReceiver(scoReceiver, filter);
        receiverRegistered = true;
    }

    private void selectInput(int input) {

        if (isRunning || waitingForBluetooth || isRecording) {

            Toast.makeText(
                    this,
                    "Stop the amplifier before changing microphone.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        selectedInput = input;
        updateInputSelection();
    }

    private void updateInputSelection() {

        if (selectedInput == INPUT_PHONE) {

            inputSourceText.setText(
                    "Selected: Phone Microphone"
            );

            phoneMicButton.setText("✓ PHONE MICROPHONE");
            bluetoothMicButton.setText("BLUETOOTH TWS MICROPHONE");

        } else {

            inputSourceText.setText(
                    "Selected: Bluetooth TWS Microphone"
            );

            phoneMicButton.setText("PHONE MICROPHONE");
            bluetoothMicButton.setText(
                    "✓ BLUETOOTH TWS MICROPHONE"
            );
        }
    }

    private void setupRecordingFolder() {

        File base = getExternalFilesDir(
                Environment.DIRECTORY_MUSIC
        );

        if (base == null) {
            base = getFilesDir();
        }

        recordingFolder = new File(
                base,
                "SoundAmplifier"
        );

        if (!recordingFolder.exists()) {
            recordingFolder.mkdirs();
        }

        folderText.setText(
                "SAVE LOCATION\n"
                        + recordingFolder.getAbsolutePath()
        );
    }

    private void checkPermissionAndStart() {

        if (Build.VERSION.SDK_INT >= 23 &&
                checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                        != PackageManager.PERMISSION_GRANTED) {

            requestPermissions(
                    new String[]{
                            Manifest.permission.RECORD_AUDIO
                    },
                    REQUEST_MIC
            );

            return;
        }

        if (selectedInput == INPUT_BLUETOOTH) {
            requestBluetoothMicrophone();
        } else {
            startAudioEngine();
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] results) {

        super.onRequestPermissionsResult(
                requestCode,
                permissions,
                results
        );

        if (requestCode == REQUEST_MIC) {

            if (results.length > 0 &&
                    results[0] == PackageManager.PERMISSION_GRANTED) {

                if (selectedInput == INPUT_BLUETOOTH) {
                    requestBluetoothMicrophone();
                } else {
                    startAudioEngine();
                }

            } else {
                statusText.setText(
                        "Microphone permission required"
                );
            }
        }
    }

    private void requestBluetoothMicrophone() {

        BluetoothAdapter adapter =
                BluetoothAdapter.getDefaultAdapter();

        if (adapter == null || !adapter.isEnabled()) {

            Toast.makeText(
                    this,
                    "Turn on Bluetooth and connect your TWS earbuds.",
                    Toast.LENGTH_LONG
            ).show();

            return;
        }

        if (!audioManager.isBluetoothScoAvailableOffCall()) {

            Toast.makeText(
                    this,
                    "This phone does not support Bluetooth SCO audio.",
                    Toast.LENGTH_LONG
            ).show();

            return;
        }

        try {

            waitingForBluetooth = true;

            startButton.setEnabled(false);

            statusText.setText(
                    "CONNECTING BLUETOOTH MICROPHONE..."
            );

            audioManager.setMode(
                    AudioManager.MODE_IN_COMMUNICATION
            );

            audioManager.setBluetoothScoOn(true);
            audioManager.startBluetoothSco();

            handler.removeCallbacks(bluetoothTimeout);
            handler.postDelayed(bluetoothTimeout, 15000);

        } catch (Exception e) {

            waitingForBluetooth = false;

            stopBluetoothRoute();

            startButton.setEnabled(true);

            statusText.setText(
                    "BLUETOOTH CONNECTION FAILED"
            );

            Toast.makeText(
                    this,
                    "Bluetooth error: " + e.getMessage(),
                    Toast.LENGTH_LONG
            ).show();
        }
    }

    /*
     * Bluetooth input + phone loudspeaker output.
     *
     * Android's legacy AudioManager routing is device-dependent.
     * This requests SCO for the microphone and speakerphone output.
     */
    private void configureBluetoothSpeakerRoute() {

        audioManager.setMode(
                AudioManager.MODE_IN_COMMUNICATION
        );

        audioManager.setBluetoothScoOn(true);

        // Request playback through the phone loudspeaker.
        audioManager.setSpeakerphoneOn(true);
    }

    private void startAudioEngine() {

        if (isRunning) {
            return;
        }

        int sampleRate = selectedInput == INPUT_BLUETOOTH
                ? BLUETOOTH_RATE
                : PHONE_RATE;

        int inputSource = selectedInput == INPUT_BLUETOOTH
                ? MediaRecorder.AudioSource.VOICE_COMMUNICATION
                : MediaRecorder.AudioSource.MIC;

        /*
         * STREAM_MUSIC is used so amplified playback is requested
         * on the phone's normal media speaker route.
         */
        int outputStream = AudioManager.STREAM_MUSIC;

        try {

            if (selectedInput == INPUT_BLUETOOTH) {
                configureBluetoothSpeakerRoute();
            }

            int minInput = AudioRecord.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
            );

            int minOutput = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
            );

            if (minInput <= 0 || minOutput <= 0) {
                throw new IOException(
                        "Audio device not supported"
                );
            }

            final int bufferSize = Math.max(
                    Math.max(minInput, minOutput) * 2,
                    8192
            );

            audioRecord = new AudioRecord(
                    inputSource,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
            );

            audioTrack = new AudioTrack(
                    outputStream,
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize,
                    AudioTrack.MODE_STREAM
            );

            if (audioRecord.getState()
                    != AudioRecord.STATE_INITIALIZED ||
                    audioTrack.getState()
                            != AudioTrack.STATE_INITIALIZED) {

                throw new IOException(
                        "Audio initialization failed"
                );
            }

            activeSampleRate = sampleRate;

            audioRecord.startRecording();
            audioTrack.play();

            isRunning = true;

            startButton.setEnabled(false);
            stopButton.setEnabled(true);
            recordButton.setEnabled(true);

            phoneMicButton.setEnabled(false);
            bluetoothMicButton.setEnabled(false);

            if (selectedInput == INPUT_BLUETOOTH) {

                statusText.setText(
                        "● TWS MIC → PHONE SPEAKER ACTIVE"
                );

            } else {

                statusText.setText(
                        "● PHONE LIVE AUDIO ACTIVE"
                );
            }

            audioThread = new Thread(() -> {

                short[] original =
                        new short[bufferSize / 2];

                short[] amplified =
                        new short[bufferSize / 2];

                try {

                    while (isRunning) {

                        AudioRecord recorder = audioRecord;
                        AudioTrack player = audioTrack;

                        if (recorder == null || player == null) {
                            break;
                        }

                        int count = recorder.read(
                                original,
                                0,
                                original.length
                        );

                        if (count <= 0) {

                            if (isRunning) {
                                throw new IOException(
                                        "Microphone read failed: "
                                                + count
                                );
                            }

                            break;
                        }

                        float gain = currentGain;

                        for (int i = 0; i < count; i++) {

                            int value =
                                    (int) (original[i] * gain);

                            amplified[i] = (short) Math.max(
                                    -32768,
                                    Math.min(32767, value)
                            );
                        }

                        int written = player.write(
                                amplified,
                                0,
                                count
                        );

                        if (written < 0 && isRunning) {

                            throw new IOException(
                                    "Audio playback failed: "
                                            + written
                            );
                        }

                        synchronized (recordingLock) {

                            if (isRecording && !isPaused) {

                                if (originalWriter != null &&
                                        amplifiedWriter != null) {

                                    originalWriter.writeSamples(
                                            original,
                                            count
                                    );

                                    amplifiedWriter.writeSamples(
                                            amplified,
                                            count
                                    );
                                }
                            }
                        }
                    }

                } catch (Exception e) {

                    final String message = e.getMessage();

                    handler.post(() -> {

                        if (isRecording) {
                            finishRecording(false);
                        }

                        stopAmplifier();

                        Toast.makeText(
                                MainActivity.this,
                                "Audio error: " + message,
                                Toast.LENGTH_LONG
                        ).show();
                    });
                }

            }, "SoundAmplifierAudioThread");

            audioThread.start();

        } catch (Exception e) {

            isRunning = false;

            releaseAudio();

            if (selectedInput == INPUT_BLUETOOTH) {
                stopBluetoothRoute();
            }

            startButton.setEnabled(true);
            stopButton.setEnabled(false);
            recordButton.setEnabled(false);

            statusText.setText(
                    "Unable to start audio"
            );

            Toast.makeText(
                    this,
                    e.getMessage(),
                    Toast.LENGTH_LONG
            ).show();
        }
    }

    private void startRecording() {

        if (!isRunning || isRecording) {
            return;
        }

        synchronized (recordingLock) {

            File originalFile = null;
            File amplifiedFile = null;

            try {

                if (!recordingFolder.exists() &&
                        !recordingFolder.mkdirs()) {

                    throw new IOException(
                            "Cannot create save folder"
                    );
                }

                String timestamp = new SimpleDateFormat(
                        "yyyyMMdd_HHmmss",
                        Locale.US
                ).format(new Date());

                String prefix = selectedInput == INPUT_BLUETOOTH
                        ? "Bluetooth_"
                        : "Phone_";

                originalFile = new File(
                        recordingFolder,
                        prefix + "Original_" + timestamp + ".wav"
                );

                amplifiedFile = new File(
                        recordingFolder,
                        prefix + "Amplified_" + timestamp + ".wav"
                );

                originalWriter = new WavWriter(
                        originalFile,
                        activeSampleRate
                );

                amplifiedWriter = new WavWriter(
                        amplifiedFile,
                        activeSampleRate
                );

                isRecording = true;
                isPaused = false;

                recordingStart = System.currentTimeMillis();
                pausedTime = 0;

                recordingTimer.setText("00:00");

                recordingState.setText("● RECORDING");
                recordingState.setTextColor(0xFFFF6B6B);

                recordButton.setEnabled(false);
                pauseButton.setEnabled(true);
                saveButton.setEnabled(true);

                pauseButton.setText("PAUSE");

                handler.removeCallbacks(timerRunnable);
                handler.post(timerRunnable);

                Toast.makeText(
                        this,
                        "Recording started. Live audio is still active.",
                        Toast.LENGTH_SHORT
                ).show();

            } catch (Exception e) {

                closeWriters();

                if (originalFile != null) {
                    originalFile.delete();
                }

                if (amplifiedFile != null) {
                    amplifiedFile.delete();
                }

                Toast.makeText(
                        this,
                        "Recording error: " + e.getMessage(),
                        Toast.LENGTH_LONG
                ).show();
            }
        }
    }

    private void togglePause() {

        if (!isRecording) {
            return;
        }

        if (!isPaused) {

            isPaused = true;
            pauseStarted = System.currentTimeMillis();

            pauseButton.setText("RESUME");

            recordingState.setText(
                    "Ⅱ RECORDING PAUSED"
            );

            recordingState.setTextColor(0xFFFFC857);

        } else {

            pausedTime +=
                    System.currentTimeMillis() - pauseStarted;

            isPaused = false;

            pauseButton.setText("PAUSE");

            recordingState.setText("● RECORDING");
            recordingState.setTextColor(0xFFFF6B6B);
        }
    }

    private void finishRecording(boolean showMessage) {

        File originalFile;
        File amplifiedFile;

        boolean hadRecording;
        boolean saveFailed = false;

        synchronized (recordingLock) {

            hadRecording = isRecording;

            if (!hadRecording) {
                return;
            }

            isRecording = false;
            isPaused = false;

            originalFile = originalWriter == null
                    ? null
                    : originalWriter.output;

            amplifiedFile = amplifiedWriter == null
                    ? null
                    : amplifiedWriter.output;

            try {

                if (originalWriter != null) {
                    originalWriter.finish();
                }

                if (amplifiedWriter != null) {
                    amplifiedWriter.finish();
                }

            } catch (Exception e) {

                saveFailed = true;

                if (originalFile != null) {
                    originalFile.delete();
                }

                if (amplifiedFile != null) {
                    amplifiedFile.delete();
                }

                Toast.makeText(
                        this,
                        "Could not save recording: "
                                + e.getMessage(),
                        Toast.LENGTH_LONG
                ).show();

            } finally {
                closeWriters();
            }
        }

        handler.removeCallbacks(timerRunnable);

        recordButton.setEnabled(isRunning);
        pauseButton.setEnabled(false);
        saveButton.setEnabled(false);

        pauseButton.setText("PAUSE");

        if (saveFailed) {

            recordingState.setText("SAVE FAILED");
            recordingTimer.setText("--:--");

        } else {

            recordingState.setText("RECORDING SAVED");
            recordingState.setTextColor(0xFF63D6B5);

            recordingTimer.setText("Saved");
        }

        refreshRecordings();

        if (showMessage && !saveFailed) {

            Toast.makeText(
                    this,
                    "Original and amplified recordings saved.",
                    Toast.LENGTH_LONG
            ).show();
        }
    }

    private void closeWriters() {

        if (originalWriter != null) {

            try {
                originalWriter.close();
            } catch (Exception ignored) {}

            originalWriter = null;
        }

        if (amplifiedWriter != null) {

            try {
                amplifiedWriter.close();
            } catch (Exception ignored) {}

            amplifiedWriter = null;
        }
    }

    private void stopBluetoothRoute() {

        handler.removeCallbacks(bluetoothTimeout);

        waitingForBluetooth = false;
        bluetoothRouteActive = false;

        try {

            audioManager.setSpeakerphoneOn(false);
            audioManager.setBluetoothScoOn(false);
            audioManager.stopBluetoothSco();

            audioManager.setMode(
                    AudioManager.MODE_NORMAL
            );

        } catch (Exception ignored) {}
    }

    private void stopAmplifier() {

        if (!isRunning &&
                audioThread == null &&
                !waitingForBluetooth) {
            return;
        }

        handler.removeCallbacks(bluetoothTimeout);

        waitingForBluetooth = false;

        if (isRecording) {
            finishRecording(true);
        }

        isRunning = false;

        try {

            if (audioRecord != null &&
                    audioRecord.getRecordingState()
                            == AudioRecord.RECORDSTATE_RECORDING) {

                audioRecord.stop();
            }

        } catch (Exception ignored) {}

        if (audioThread != null &&
                Thread.currentThread() != audioThread) {

            try {
                audioThread.join(3000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }

            audioThread = null;
        }

        releaseAudio();

        if (selectedInput == INPUT_BLUETOOTH) {
            stopBluetoothRoute();
        } else {
            try {
                audioManager.setMode(AudioManager.MODE_NORMAL);
                audioManager.setSpeakerphoneOn(false);
            } catch (Exception ignored) {}
        }

        startButton.setEnabled(true);
        stopButton.setEnabled(false);

        recordButton.setEnabled(false);
        pauseButton.setEnabled(false);
        saveButton.setEnabled(false);

        phoneMicButton.setEnabled(true);
        bluetoothMicButton.setEnabled(true);

        statusText.setText("AMPLIFIER STOPPED");
    }

    private void releaseAudio() {

        try {

            if (audioRecord != null) {
                audioRecord.release();
                audioRecord = null;
            }

        } catch (Exception ignored) {}

        try {

            if (audioTrack != null) {

                audioTrack.stop();
                audioTrack.release();

                audioTrack = null;
            }

        } catch (Exception ignored) {}
    }

    private void refreshRecordings() {

        if (recordingsList == null) {
            return;
        }

        recordingsList.removeAllViews();

        if (recordingFolder == null ||
                !recordingFolder.exists()) {

            addEmptyMessage();
            return;
        }

        File[] files = recordingFolder.listFiles(
                (dir, name) -> name.toLowerCase(Locale.US)
                        .endsWith(".wav")
        );

        if (files == null || files.length == 0) {
            addEmptyMessage();
            return;
        }

        Arrays.sort(
                files,
                (a, b) -> Long.compare(
                        b.lastModified(),
                        a.lastModified()
                )
        );

        for (File file : files) {
            addRecordingRow(file);
        }
    }

    private void addEmptyMessage() {

        TextView empty = new TextView(this);

        empty.setText(
                "No recordings yet.\nYour saved audio will appear here."
        );

        empty.setTextColor(0xFF9EAFBE);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(12, 28, 12, 28);

        recordingsList.addView(empty);
    }

    private void addRecordingRow(File file) {

        LinearLayout card = new LinearLayout(this);

        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(14, 14, 14, 14);
        card.setBackgroundColor(0xFF1D2B38);

        LinearLayout.LayoutParams cardParams =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );

        cardParams.setMargins(0, 0, 0, 12);

        card.setLayoutParams(cardParams);

        TextView name = new TextView(this);

        name.setText(file.getName());
        name.setTextColor(0xFFFFFFFF);
        name.setTextSize(14);
        name.setPadding(0, 0, 0, 6);

        card.addView(name);

        TextView details = new TextView(this);

        details.setText(
                formatSize(file.length()) + "  •  "
                        + new SimpleDateFormat(
                                "dd MMM yyyy, hh:mm a",
                                Locale.getDefault()
                        ).format(new Date(file.lastModified()))
        );

        details.setTextColor(0xFF9EAFBE);
        details.setTextSize(12);

        card.addView(details);

        LinearLayout actions = new LinearLayout(this);

        actions.setOrientation(LinearLayout.HORIZONTAL);

        Button play = smallButton("PLAY");
        Button rename = smallButton("RENAME");
        Button share = smallButton("SHARE");
        Button delete = smallButton("DELETE");

        play.setOnClickListener(
                v -> playFile(file, play)
        );

        rename.setOnClickListener(
                v -> renameFile(file)
        );

        share.setOnClickListener(
                v -> shareFile(file)
        );

        delete.setOnClickListener(
                v -> deleteFile(file)
        );

        actions.addView(play, buttonParams());
        actions.addView(rename, buttonParams());
        actions.addView(share, buttonParams());
        actions.addView(delete, buttonParams());

        card.addView(actions);

        recordingsList.addView(card);
    }

    private Button smallButton(String text) {

        Button button = new Button(this);

        button.setText(text);
        button.setTextSize(9);
        button.setPadding(2, 2, 2, 2);

        return button;
    }

    private LinearLayout.LayoutParams buttonParams() {

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1
                );

        params.setMargins(2, 6, 2, 0);

        return params;
    }

    private String formatSize(long bytes) {

        return String.format(
                Locale.US,
                "%.1f KB",
                bytes / 1024f
        );
    }

    private void playFile(File file, Button button) {

        stopPlayback();

        try {

            mediaPlayer = new MediaPlayer();

            mediaPlayer.setDataSource(
                    file.getAbsolutePath()
            );

            mediaPlayer.setOnPreparedListener(mp -> {

                mp.start();
                button.setText("PLAYING");
            });

            mediaPlayer.setOnCompletionListener(mp -> {

                button.setText("PLAY");
                stopPlayback();
            });

            mediaPlayer.setOnErrorListener((mp, what, extra) -> {

                button.setText("PLAY");

                stopPlayback();

                Toast.makeText(
                        this,
                        "Playback failed",
                        Toast.LENGTH_SHORT
                ).show();

                return true;
            });

            mediaPlayer.prepareAsync();

        } catch (Exception e) {

            stopPlayback();

            button.setText("PLAY");

            Toast.makeText(
                    this,
                    "Cannot play file",
                    Toast.LENGTH_SHORT
            ).show();
        }
    }

    private void stopPlayback() {

        if (mediaPlayer != null) {

            try {

                if (mediaPlayer.isPlaying()) {
                    mediaPlayer.stop();
                }

                mediaPlayer.release();

            } catch (Exception ignored) {}

            mediaPlayer = null;
        }
    }

    private void renameFile(File file) {

        EditText input = new EditText(this);

        input.setSingleLine(true);

        input.setText(
                file.getName().replace(".wav", "")
        );

        new AlertDialog.Builder(this)
                .setTitle("Rename recording")
                .setView(input)
                .setNegativeButton("CANCEL", null)
                .setPositiveButton("SAVE", (dialog, which) -> {

                    String newName = input.getText()
                            .toString()
                            .trim();

                    if (newName.isEmpty() ||
                            newName.contains("/") ||
                            newName.contains("\\") ||
                            newName.contains(":")) {

                        Toast.makeText(
                                this,
                                "Invalid file name",
                                Toast.LENGTH_SHORT
                        ).show();

                        return;
                    }

                    File destination = new File(
                            recordingFolder,
                            newName + ".wav"
                    );

                    if (destination.exists()) {

                        Toast.makeText(
                                this,
                                "Name already exists",
                                Toast.LENGTH_SHORT
                        ).show();

                        return;
                    }

                    if (file.renameTo(destination)) {
                        refreshRecordings();
                    } else {

                        Toast.makeText(
                                this,
                                "Rename failed",
                                Toast.LENGTH_SHORT
                        ).show();
                    }

                })
                .show();
    }

    private void deleteFile(File file) {

        new AlertDialog.Builder(this)
                .setTitle("Delete recording?")
                .setMessage(
                        "This will permanently delete "
                                + file.getName()
                )
                .setNegativeButton("CANCEL", null)
                .setPositiveButton("DELETE", (dialog, which) -> {

                    if (file.delete()) {
                        refreshRecordings();
                    } else {

                        Toast.makeText(
                                this,
                                "Delete failed",
                                Toast.LENGTH_SHORT
                        ).show();
                    }
                })
                .show();
    }

    private void shareFile(File file) {

        try {

            Uri uri =
                    androidx.core.content.FileProvider.getUriForFile(
                            this,
                            getPackageName() + ".provider",
                            file
                    );

            Intent intent = new Intent(Intent.ACTION_SEND);

            intent.setType("audio/wav");

            intent.putExtra(
                    Intent.EXTRA_STREAM,
                    uri
            );

            intent.addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
            );

            startActivity(
                    Intent.createChooser(
                            intent,
                            "Share recording"
                    )
            );

        } catch (Exception e) {

            Toast.makeText(
                    this,
                    "Unable to share recording",
                    Toast.LENGTH_SHORT
            ).show();
        }
    }

    @Override
    protected void onDestroy() {

        stopAmplifier();
        stopPlayback();

        handler.removeCallbacks(timerRunnable);
        handler.removeCallbacks(bluetoothTimeout);

        if (receiverRegistered) {

            try {
                unregisterReceiver(scoReceiver);
            } catch (Exception ignored) {}

            receiverRegistered = false;
        }

        super.onDestroy();
    }

    private static class WavWriter {

        final File output;

        private final RandomAccessFile file;
        private final int sampleRate;

        private long dataSize = 0;
        private boolean finished = false;

        WavWriter(File output, int sampleRate)
                throws IOException {

            this.output = output;
            this.sampleRate = sampleRate;

            file = new RandomAccessFile(output, "rw");

            file.setLength(0);
            file.write(new byte[44]);
        }

        void writeSamples(short[] samples, int count)
                throws IOException {

            if (finished) {
                throw new IOException(
                        "Recording already closed"
                );
            }

            byte[] bytes = new byte[count * 2];

            for (int i = 0; i < count; i++) {

                bytes[i * 2] =
                        (byte) (samples[i] & 0xff);

                bytes[i * 2 + 1] =
                        (byte) ((samples[i] >> 8) & 0xff);
            }

            file.write(bytes);

            dataSize += bytes.length;
        }

        void finish() throws IOException {

            if (finished) {
                return;
            }

            if (dataSize > 0x7fffffffL - 36) {

                throw new IOException(
                        "Recording is too large"
                );
            }

            file.seek(0);

            writeText("RIFF");
            writeInt((int) (36 + dataSize));

            writeText("WAVE");
            writeText("fmt ");

            writeInt(16);

            writeShort((short) 1);
            writeShort((short) 1);

            writeInt(sampleRate);
            writeInt(sampleRate * 2);

            writeShort((short) 2);
            writeShort((short) 16);

            writeText("data");
            writeInt((int) dataSize);

            file.close();

            finished = true;
        }

        private void writeText(String text)
                throws IOException {

            file.write(
                    text.getBytes("US-ASCII")
            );
        }

        private void writeInt(int value)
                throws IOException {

            file.write(value & 0xff);
            file.write((value >> 8) & 0xff);
            file.write((value >> 16) & 0xff);
            file.write((value >> 24) & 0xff);
        }

        private void writeShort(short value)
                throws IOException {

            file.write(value & 0xff);
            file.write((value >> 8) & 0xff);
        }

        void close() throws IOException {

            if (!finished) {

                finished = true;
                file.close();
            }
        }
    }
}
