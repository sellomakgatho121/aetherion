package com.omarqaterge.hermesmobile;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;

/** The small answer box the question chip opens: Android's promoted chip may not draw a text field (HyperOS drops it),
 *  so tapping the chip opens this over whatever is on screen. It isn't shown over the lock screen, so Android asks for
 *  the unlock first. An answer goes the way a chip's choice button does: HermesService.ACTION_ANSWER with kind "ask". */
public class AnswerBox extends Activity {
    static final String EXTRA_QUESTION = "question";
    static final String EXTRA_SESSION = "session";
    static final String EXTRA_CHOICES = "choices";

    /** The process-wide backdrop the glass showed before this box swapped in the palette's own. */
    private Bitmap prevBackdrop;
    private float prevBackdropScale = 1f;
    private boolean ownBackdrop;

    @Override
    protected void onCreate(Bundle state) {
        // The box follows the app's saved appearance, not only the phone's night mode.
        boolean night = Palette.fromPrefs(this).dark;
        setTheme(night ? android.R.style.Theme_DeviceDefault_Dialog_NoActionBar : android.R.style.Theme_DeviceDefault_Light_Dialog_NoActionBar);
        super.onCreate(state);
        show();
    }

    @Override
    protected void onDestroy() {
        // The glass backdrop is process-wide: hand back the one the screen behind this box was using.
        if (ownBackdrop) LiquidComponents.setBackdrop(prevBackdrop, prevBackdropScale);
        super.onDestroy();
    }

    /** A newer question reuses the open box. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        show();
    }

    void show() {
        Intent in = getIntent();
        String session = in.getStringExtra(EXTRA_SESSION);
        ArrayList<String> choices = in.getStringArrayListExtra(EXTRA_CHOICES);
        int pad = dp(20);
        Palette pal = Palette.fromPrefs(this);
        boolean glass = LiquidComponents.supported();
        if (glass) {
            LiquidComponents.setAccent(pal.accent);
            LiquidComponents.setSurfaceTint(pal.bg);
            LiquidComponents.syncAccessibility(this);
            // No screen capture here: one palette-tinted pixel is the backdrop the box's own glass samples.
            if (!ownBackdrop) {
                prevBackdrop = LiquidComponents.backdrop();
                prevBackdropScale = LiquidComponents.backdropScale();
                ownBackdrop = true;
            }
            Bitmap own = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
            own.setPixel(0, 0, Palette.mixColor(pal.bg, pal.accent, 0.08f));
            LiquidComponents.setBackdrop(own, 1f);
        }
        getWindow().setBackgroundDrawable(new ColorDrawable(pal.bg));
        getWindow().setStatusBarColor(pal.bg);
        getWindow().setNavigationBarColor(pal.bg);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad, pad, dp(12));

        TextView title = new TextView(this);
        title.setText("Aetherion asks");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTextColor(pal.text);
        box.addView(title);

        TextView question = new TextView(this);
        question.setText(in.getStringExtra(EXTRA_QUESTION));
        question.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        question.setTextColor(pal.text);
        question.setPadding(0, dp(8), 0, dp(8));
        box.addView(question);

        if (choices != null) for (String c : choices) {
            View choice;
            if (glass) {
                choice = LiquidComponents.button(this, c, false, () -> send(session, c));
            } else {
                Button plain = new Button(this);
                plain.setAllCaps(false);
                plain.setText(c);
                plain.setOnClickListener(v -> send(session, c));
                choice = plain;
            }
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.topMargin = dp(4);
            box.addView(choice, clp);
        }

        EditText field = new EditText(this);
        field.setHint("Your answer");
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setMaxLines(5);
        field.setTextColor(pal.text);
        field.setHintTextColor(pal.dim);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.topMargin = dp(8);
        if (glass) {
            field.setBackground(null);
            field.setPadding(dp(12), dp(8), dp(12), dp(8));
            box.addView(LiquidComponents.panel(this, field), flp);
        } else {
            box.addView(field, flp);
        }

        LinearLayout row = new LinearLayout(this);
        row.setGravity(android.view.Gravity.END);
        row.setPadding(pad, 0, pad, dp(8));
        Runnable openChat = () -> {
            Intent app = IntentGate.mark(this, new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK));
            if (session != null && !session.isEmpty()) app.putExtra("session", session);
            String typed = field.getText().toString().trim();
            if (!typed.isEmpty()) app.putExtra("draft", typed);
            startActivity(app);
            finishAndRemoveTask();
        };
        final Button sendButton;
        if (glass) {
            Button open = LiquidComponents.button(this, "Open chat", false, openChat);
            sendButton = LiquidComponents.button(this, "Send", true, () -> send(session, field.getText().toString().trim()));
            LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(0, dp(44), 1f);
            olp.rightMargin = dp(8);
            row.addView(open, olp);
            row.addView(sendButton, new LinearLayout.LayoutParams(0, dp(44), 1f));
        } else {
            Button open = new Button(this, null, android.R.attr.borderlessButtonStyle);
            open.setAllCaps(false);
            open.setText("Open chat");
            open.setOnClickListener(v -> openChat.run());
            row.addView(open);
            Button plainSend = new Button(this, null, android.R.attr.borderlessButtonStyle);
            plainSend.setAllCaps(false);
            plainSend.setText("Send");
            plainSend.setOnClickListener(v -> send(session, field.getText().toString().trim()));
            row.addView(plainSend);
            sendButton = plainSend;
        }

        // Disabled Send reads as dimmed; the text field turns it on once there is a non-blank answer.
        sendButton.setEnabled(false);
        if (glass) sendButton.setAlpha(0.45f);
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                boolean ready = s.toString().trim().length() > 0;
                sendButton.setEnabled(ready);
                if (glass) sendButton.setAlpha(ready ? 1f : 0.45f);
            }
        });

        // The buttons stay under the scrolling part, so long choices and the keyboard can't push Send off the screen.
        ScrollView scroll = new ScrollView(this);
        scroll.addView(glass ? LiquidComponents.panel(this, box) : box,
                new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(row);
        setContentView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        field.requestFocus();
    }

    void send(String session, String text) {
        if (text.isEmpty()) return;
        startService(new Intent(this, HermesService.class).setAction(HermesService.ACTION_ANSWER)
                .putExtra("kind", "ask").putExtra("session", session == null ? "" : session).putExtra("text", text));
        finishAndRemoveTask();
    }

    int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
