package com.eyeredness.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Typeface;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.InputStream;
import java.text.DateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int REQ_CAMERA = 1;
    private static final int REQ_GALLERY = 2;
    private static final int MAX_SIDE = 2048;

    private EyeSelectView eyeView;
    private TextView resultText;
    private Button saveButton;
    private RadioGroup eyeGroup;
    private SeekBar widthBar, heightBar;
    private HistoryStore history;
    private File pendingPhoto;
    private RednessAnalyzer.Result lastResult;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        history = new HistoryStore(this);
        if (state != null && state.getString("pending") != null) {
            pendingPhoto = new File(state.getString("pending"));
        }
        setContentView(buildUi());
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (pendingPhoto != null) out.putString("pending", pendingPhoto.getAbsolutePath());
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFFF5F7FA);
        root.setFitsSystemWindows(true);

        TextView title = new TextView(this);
        title.setText("Eye Redness Meter");
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.WHITE);
        title.setBackgroundColor(0xFF1E3A5F);
        title.setPadding(dp(16), dp(12), dp(16), dp(12));
        root.addView(title);

        LinearLayout topRow = row();
        topRow.addView(button("Camera", v -> openCamera()), weight());
        topRow.addView(button("Gallery", v -> openGallery()), weight());
        topRow.addView(button("History", v -> showHistory()), weight());
        topRow.addView(button("Help", v -> showHelp()), weight());
        root.addView(topRow);

        eyeView = new EyeSelectView(this);
        eyeView.setOnChangeListener(this::clearResult);
        root.addView(eyeView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView hint = new TextView(this);
        hint.setText("Drag / pinch the photo so the yellow oval covers only the white of the eye.");
        hint.setTextSize(12);
        hint.setPadding(dp(12), dp(4), dp(12), 0);
        root.addView(hint);

        widthBar = slider(root, "Oval width", 45);
        heightBar = slider(root, "Oval height", 22);

        LinearLayout actRow = row();
        eyeGroup = new RadioGroup(this);
        eyeGroup.setOrientation(RadioGroup.HORIZONTAL);
        RadioButton left = new RadioButton(this);
        left.setText("Left eye");
        left.setId(View.generateViewId());
        RadioButton right = new RadioButton(this);
        right.setText("Right eye");
        right.setId(View.generateViewId());
        eyeGroup.addView(left);
        eyeGroup.addView(right);
        eyeGroup.check(left.getId());
        actRow.addView(eyeGroup, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f));
        Button analyze = button("Measure", v -> analyze());
        analyze.setTypeface(Typeface.DEFAULT_BOLD);
        actRow.addView(analyze, weight());
        root.addView(actRow);

        ScrollView sv = new ScrollView(this);
        LinearLayout resBox = new LinearLayout(this);
        resBox.setOrientation(LinearLayout.VERTICAL);
        resBox.setPadding(dp(12), 0, dp(12), dp(8));
        resultText = new TextView(this);
        resultText.setTextSize(14);
        resultText.setText("No measurement yet.");
        resBox.addView(resultText);
        saveButton = button("Save to history", v -> save());
        saveButton.setEnabled(false);
        resBox.addView(saveButton);
        sv.addView(resBox);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(170)));
        return root;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(6), dp(2), dp(6), dp(2));
        return r;
    }

    private LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    private Button button(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    private SeekBar slider(LinearLayout parent, String label, int initial) {
        LinearLayout r = row();
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(12);
        t.setMinWidth(dp(80));
        r.addView(t);
        SeekBar s = new SeekBar(this);
        s.setMax(90);
        s.setProgress(initial - 5);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean user) { updateOval(); }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        r.addView(s, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        parent.addView(r);
        return s;
    }

    private void updateOval() {
        if (widthBar == null || heightBar == null) return;
        eyeView.setOvalSize((widthBar.getProgress() + 5) / 100f, (heightBar.getProgress() + 5) / 100f);
        clearResult();
    }

    private void clearResult() {
        if (lastResult != null) {
            lastResult = null;
            saveButton.setEnabled(false);
            resultText.setText("Oval moved. Tap Measure again.");
        }
    }

    // ---- photo input ----

    private void openCamera() {
        try {
            File dir = new File(getCacheDir(), "photos");
            dir.mkdirs();
            File[] old = dir.listFiles();
            if (old != null) for (File f : old) f.delete();
            pendingPhoto = new File(dir, "eye_" + System.currentTimeMillis() + ".jpg");
            Uri uri = FileProvider.getUriForFile(this, "com.eyeredness.app.fileprovider", pendingPhoto);
            Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            i.putExtra(MediaStore.EXTRA_OUTPUT, uri);
            i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(i, REQ_CAMERA);
        } catch (ActivityNotFoundException e) {
            toast("No camera app found. Use Gallery instead.");
        } catch (Exception e) {
            toast("Could not open camera: " + e.getMessage());
        }
    }

    private void openGallery() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(Intent.createChooser(i, "Choose eye photo"), REQ_GALLERY);
        } catch (ActivityNotFoundException e) {
            toast("No gallery app found.");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK) return;
        Uri uri = null;
        if (req == REQ_CAMERA && pendingPhoto != null && pendingPhoto.length() > 0) {
            uri = Uri.fromFile(pendingPhoto);
        } else if (req == REQ_GALLERY && data != null) {
            uri = data.getData();
        }
        if (uri == null) {
            toast("No photo received.");
            return;
        }
        Bitmap b = loadBitmap(uri);
        if (b == null) {
            toast("Could not read that photo.");
            return;
        }
        eyeView.setBitmap(b);
        lastResult = null;
        saveButton.setEnabled(false);
        resultText.setText("Now zoom in on the eye and tap Measure.");
    }

    private Bitmap loadBitmap(Uri uri) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, o);
            }
            int sample = 1;
            while (Math.max(o.outWidth, o.outHeight) / sample > MAX_SIDE) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            Bitmap b;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                b = BitmapFactory.decodeStream(in, null, o2);
            }
            if (b == null) return null;
            int orientation = ExifInterface.ORIENTATION_NORMAL;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in != null) {
                    orientation = new ExifInterface(in).getAttributeInt(
                            ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                }
            } catch (Exception ignored) {
            }
            Matrix m = new Matrix();
            switch (orientation) {
                case ExifInterface.ORIENTATION_ROTATE_90: m.postRotate(90); break;
                case ExifInterface.ORIENTATION_ROTATE_180: m.postRotate(180); break;
                case ExifInterface.ORIENTATION_ROTATE_270: m.postRotate(270); break;
                case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: m.postScale(-1, 1); break;
                default: return b;
            }
            return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    // ---- measurement ----

    private String currentEye() {
        RadioButton rb = findViewById(eyeGroup.getCheckedRadioButtonId());
        return rb != null && rb.getText().toString().startsWith("Right") ? "Right" : "Left";
    }

    private void analyze() {
        if (!eyeView.hasImage()) {
            toast("Take or choose a photo first.");
            return;
        }
        float[] o = eyeView.ovalInImage();
        RednessAnalyzer.Result r = RednessAnalyzer.analyze(eyeView.getBitmap(), o[0], o[1], o[2], o[3]);
        if (r == null) {
            toast("The oval is not on the photo. Move the photo under the oval.");
            return;
        }
        eyeView.setMask(r.mask, r.maskLeft, r.maskTop);
        lastResult = r;
        saveButton.setEnabled(r.samples > 0);
        showResult(r);
    }

    private void showResult(RednessAnalyzer.Result r) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        int s = sb.length();
        sb.append("Redness score: ").append(String.valueOf(r.score)).append(" / 100\n");
        sb.setSpan(new RelativeSizeSpan(1.5f), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new StyleSpan(Typeface.BOLD), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new ForegroundColorSpan(r.color()), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s = sb.length();
        sb.append(r.category()).append('\n');
        sb.setSpan(new StyleSpan(Typeface.BOLD), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.append(String.format(Locale.US,
                "Red tint (mean a*): %.1f\nRed vessel area: %.1f%% (highlighted in cyan)\nIgnored as too dark: %.0f%%\n",
                r.meanA, r.vesselPercent, r.ignoredPercent));
        HistoryStore.Entry prev = history.latest(currentEye());
        if (prev != null) {
            int d = r.score - prev.score;
            sb.append(String.format(Locale.US, "Last saved %s eye: %d (%s%d)\n",
                    prev.eye.toLowerCase(Locale.US), prev.score, d >= 0 ? "+" : "", d));
        }
        if (r.warning != null) {
            s = sb.length();
            sb.append("⚠ ").append(r.warning).append('\n');
            sb.setSpan(new ForegroundColorSpan(0xFFB71C1C), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        resultText.setText(sb);
    }

    private void save() {
        if (lastResult == null) return;
        history.add(currentEye(), lastResult);
        saveButton.setEnabled(false);
        toast("Saved " + currentEye().toLowerCase(Locale.US) + " eye: " + lastResult.score);
    }

    private void showHistory() {
        List<HistoryStore.Entry> list = history.load();
        StringBuilder sb = new StringBuilder();
        DateFormat df = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
        if (list.isEmpty()) sb.append("No saved measurements yet.");
        for (HistoryStore.Entry e : list) {
            sb.append(df.format(new Date(e.time))).append("\n   ")
              .append(e.eye).append(" eye: ").append(e.score)
              .append(String.format(Locale.US, "   (a* %.1f, vessels %.1f%%)\n\n", e.meanA, e.vesselPercent));
        }
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle("History")
                .setMessage(sb.toString())
                .setPositiveButton("Close", null);
        if (!list.isEmpty()) {
            b.setNegativeButton("Clear all", (d, w) -> new AlertDialog.Builder(this)
                    .setMessage("Delete all saved measurements?")
                    .setPositiveButton("Delete", (d2, w2) -> history.clear())
                    .setNegativeButton("Cancel", null).show());
        }
        b.show();
    }

    private void showHelp() {
        new AlertDialog.Builder(this)
                .setTitle("How to measure")
                .setMessage(
                        "1. Take a close, sharp photo of one eye in good, even light (daylight or flash). "
                        + "Look up or to the side so plenty of the white shows.\n\n"
                        + "2. Drag and pinch the photo so the yellow oval covers only the white of the eye — "
                        + "not the iris, eyelid or skin. Resize the oval with the sliders.\n\n"
                        + "3. Tap Measure. Red vessels are highlighted in cyan; dark areas that were ignored are shaded.\n\n"
                        + "Score: 0–24 clear, 25–49 mild, 50–74 moderate, 75–100 severe redness.\n\n"
                        + "For tracking over time, use the same light, distance and camera each time; "
                        + "lighting changes the score.\n\n"
                        + "This is not a medical device. See an eye doctor for pain, vision changes, "
                        + "light sensitivity, injury, or redness that does not improve.")
                .setPositiveButton("OK", null)
                .show();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}
