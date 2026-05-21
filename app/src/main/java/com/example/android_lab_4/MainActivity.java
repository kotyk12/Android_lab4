package com.example.android_lab_4;
import android.Manifest;
import android.annotation.SuppressLint;
import android.content.pm.PackageManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

public class MainActivity extends AppCompatActivity implements SurfaceHolder.Callback {

    // UI
    private SurfaceView    surfaceView;
    private View           videoContainer;
    private TextView       textViewFileName;
    private TextView       textViewTime;
    private SeekBar        seekBar;
    private ImageButton    btnPlayPause;
    private ImageButton    btnStop;
    private ImageButton    btnPickFile;
    private TextView       textViewHint;
    private LinearLayout   controlPanel;

    // MediaPlayer
    private MediaPlayer    mediaPlayer;
    private SurfaceHolder  surfaceHolder;
    private boolean        isPrepared   = false;
    private boolean        isVideo      = false;
    private boolean        isUserSeeking = false;

    private final Handler  handler      = new Handler(Looper.getMainLooper());
    private final Runnable seekUpdater  = new Runnable() {
        @Override public void run() {
            if (mediaPlayer != null && isPrepared && mediaPlayer.isPlaying()) {
                seekBar.setProgress(mediaPlayer.getCurrentPosition());
                updateTimeLabel();
            }
            handler.postDelayed(this, 500);
        }
    };

    private final ActivityResultLauncher<String> filePicker =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) loadMedia(uri);
            });

    private final ActivityResultLauncher<String[]> permLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                boolean granted = Boolean.TRUE.equals(result.get(Manifest.permission.READ_MEDIA_AUDIO))
                        || Boolean.TRUE.equals(result.get(Manifest.permission.READ_MEDIA_VIDEO))
                        || Boolean.TRUE.equals(result.get(Manifest.permission.READ_EXTERNAL_STORAGE));
                if (granted) openFilePicker();
                else Toast.makeText(this, "Дозвіл не надано", Toast.LENGTH_SHORT).show();
            });

    @SuppressLint("WrongViewCast")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        surfaceView      = findViewById(R.id.surfaceView);
        videoContainer   = findViewById(R.id.videoContainer);
        textViewFileName = findViewById(R.id.textViewFileName);
        textViewTime     = findViewById(R.id.textViewTime);
        seekBar          = findViewById(R.id.seekBar);
        btnPlayPause     = findViewById(R.id.btnPlayPause);
        btnStop          = findViewById(R.id.btnStop);
        btnPickFile      = findViewById(R.id.btnPickFile);
        textViewHint     = findViewById(R.id.textViewHint);
        controlPanel     = findViewById(R.id.controlPanel);

        surfaceHolder = surfaceView.getHolder();
        surfaceHolder.addCallback(this);

        btnPickFile.setOnClickListener(v -> checkPermissionAndPick());

        btnPlayPause.setOnClickListener(v -> {
            if (mediaPlayer == null || !isPrepared) return;
            if (mediaPlayer.isPlaying()) pauseMedia();
            else playMedia();
        });

        btnStop.setOnClickListener(v -> stopMedia());

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser && isPrepared) {
                    mediaPlayer.seekTo(progress);
                    updateTimeLabel();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { isUserSeeking = true; }
            @Override public void onStopTrackingTouch(SeekBar sb)  { isUserSeeking = false; }
        });

        setControlsEnabled(false);
    }


    private void checkPermissionAndPick() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            boolean audioOk = ContextCompat.checkSelfPermission(this,
                    Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED;
            boolean videoOk = ContextCompat.checkSelfPermission(this,
                    Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED;
            if (audioOk && videoOk) { openFilePicker(); return; }
            permLauncher.launch(new String[]{
                    Manifest.permission.READ_MEDIA_AUDIO,
                    Manifest.permission.READ_MEDIA_VIDEO});
        } else {
            boolean ok = ContextCompat.checkSelfPermission(this,
                    Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
            if (ok) { openFilePicker(); return; }
            permLauncher.launch(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE});
        }
    }

    private void openFilePicker() {
        // "*/*" щоб вибрати і аудіо, і відео
        filePicker.launch("*/*");
    }


    private void loadMedia(Uri uri) {
        releasePlayer();

        String mime = getContentResolver().getType(uri);
        isVideo = mime != null && mime.startsWith("video");

        String name = UriUtils.getFileName(this, uri);
        textViewFileName.setText(name != null ? name : uri.getLastPathSegment());

        videoContainer.setVisibility(isVideo ? View.VISIBLE : View.GONE);
        textViewHint.setVisibility(View.GONE);

        mediaPlayer = new MediaPlayer();
        try {
            mediaPlayer.setDataSource(this, uri);

            if (isVideo && surfaceHolder.getSurface().isValid()) {
                mediaPlayer.setDisplay(surfaceHolder);
            }

            mediaPlayer.setOnPreparedListener(mp -> {
                isPrepared = true;
                seekBar.setMax(mp.getDuration());
                seekBar.setProgress(0);
                updateTimeLabel();
                setControlsEnabled(true);

                if (isVideo) {
                    int vw = mp.getVideoWidth();
                    int vh = mp.getVideoHeight();
                    if (vw > 0 && vh > 0) {
                        int screenW = getResources().getDisplayMetrics().widthPixels;
                        int scaledH = (int) ((float) vh / vw * screenW);
                        surfaceView.getLayoutParams().height = scaledH;
                        surfaceView.requestLayout();
                    }
                }
                playMedia();
                Toast.makeText(this, "Готово до відтворення", Toast.LENGTH_SHORT).show();
            });

            mediaPlayer.setOnCompletionListener(mp -> {
                btnPlayPause.setImageResource(android.R.drawable.ic_media_play);
                seekBar.setProgress(0);
                updateTimeLabel();
                handler.removeCallbacks(seekUpdater);
            });

            mediaPlayer.setOnErrorListener((mp, what, extra) -> {
                Toast.makeText(this, "Помилка відтворення (код " + what + ")", Toast.LENGTH_LONG).show();
                releasePlayer();
                return true;
            });

            mediaPlayer.prepareAsync();
            Toast.makeText(this, "Завантаження...", Toast.LENGTH_SHORT).show();

        } catch (Exception e) {
            Toast.makeText(this, "Не вдалося відкрити файл: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
            releasePlayer();
        }
    }

    private void playMedia() {
        if (mediaPlayer == null || !isPrepared) return;
        mediaPlayer.start();
        btnPlayPause.setImageResource(android.R.drawable.ic_media_pause);
        handler.post(seekUpdater);
    }

    private void pauseMedia() {
        if (mediaPlayer == null || !isPrepared) return;
        mediaPlayer.pause();
        btnPlayPause.setImageResource(android.R.drawable.ic_media_play);
        handler.removeCallbacks(seekUpdater);
    }

    private void stopMedia() {
        if (mediaPlayer == null || !isPrepared) return;
        mediaPlayer.stop();
        isPrepared = false;
        btnPlayPause.setImageResource(android.R.drawable.ic_media_play);
        seekBar.setProgress(0);
        textViewTime.setText("00:00 / 00:00");
        handler.removeCallbacks(seekUpdater);
        setControlsEnabled(false);

        try {
            mediaPlayer.prepare();
            isPrepared = true;
            seekBar.setMax(mediaPlayer.getDuration());
            setControlsEnabled(true);
        } catch (Exception ignored) {}
    }

    private void updateTimeLabel() {
        if (mediaPlayer == null || !isPrepared) return;
        int cur = mediaPlayer.getCurrentPosition();
        int dur = mediaPlayer.getDuration();
        textViewTime.setText(formatTime(cur) + " / " + formatTime(dur));
    }

    private String formatTime(int ms) {
        int s = ms / 1000;
        return String.format("%02d:%02d", s / 60, s % 60);
    }

    private void setControlsEnabled(boolean enabled) {
        btnPlayPause.setEnabled(enabled);
        btnStop.setEnabled(enabled);
        seekBar.setEnabled(enabled);
        controlPanel.setAlpha(enabled ? 1f : 0.4f);
    }

    private void releasePlayer() {
        handler.removeCallbacks(seekUpdater);
        if (mediaPlayer != null) {
            try { mediaPlayer.stop(); } catch (Exception ignored) {}
            mediaPlayer.release();
            mediaPlayer = null;
        }
        isPrepared = false;
        setControlsEnabled(false);
    }


    @Override public void surfaceCreated(SurfaceHolder holder) {
        if (mediaPlayer != null && isVideo) mediaPlayer.setDisplay(holder);
    }
    @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int t) {}
    @Override public void surfaceDestroyed(SurfaceHolder holder) {
        if (mediaPlayer != null) mediaPlayer.setDisplay(null);
    }


    @Override protected void onPause()  { super.onPause();  if (mediaPlayer != null && mediaPlayer.isPlaying()) pauseMedia(); }
    @Override protected void onDestroy(){ super.onDestroy(); releasePlayer(); }
}