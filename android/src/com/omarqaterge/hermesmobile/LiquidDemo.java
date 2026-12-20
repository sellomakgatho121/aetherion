package com.omarqaterge.hermesmobile;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Device smoke test for LiquidComponents: real AGSL surfaces with a captured-style backdrop. */
public class LiquidDemo extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LiquidComponents.setBackdrop(backdrop(1080, 1900));
        LiquidComponents.setIntensities(1f, 1f, 1f);
        LiquidComponents.syncAccessibility(this);

        int dp = Math.round(getResources().getDisplayMetrics().density);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(Color.rgb(14, 14, 17));
        int pad = 12 * dp;
        col.setPadding(pad, pad, pad, pad);

        col.addView(LiquidComponents.bar(this, "Hermux"), new LinearLayout.LayoutParams(-1, -2));
        space(col, dp);

        col.addView(LiquidComponents.card(this, "First question", "Streams are a sequence of values over time."), width(col));
        space(col, dp);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.addView(LiquidComponents.button(this, "Allow", true, null), weight());
        buttons.addView(LiquidComponents.button(this, "Deny", false, null), weight());
        col.addView(buttons, width(col));
        space(col, dp);

        col.addView(LiquidComponents.segmented(this, new String[] { "Chat", "Views", "Skins" }, 0, i -> { }), width(col));
        space(col, dp);

        TextView label = new TextView(this);
        label.setText("REFRACTION");
        label.setTextColor(Color.rgb(190, 190, 200));
        label.setTextSize(12);
        col.addView(label);
        col.addView(LiquidComponents.slider(this, 0.5f, v -> LiquidComponents.setIntensities(v * 2f, v * 2f, v * 2f)), width(col));
        space(col, dp);

        TextView body = new TextView(this);
        body.setText("Glass is only on functional layers. Text stays sharp on top.");
        body.setTextColor(Color.rgb(220, 220, 228));
        body.setTextSize(15);
        col.addView(LiquidComponents.sheet(this, body), width(col));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(col, new ScrollView.LayoutParams(-1, -2));
        setContentView(scroll);
    }

    private ViewGroup.LayoutParams width(LinearLayout parent) {
        return new LinearLayout.LayoutParams(-1, -2);
    }
    private LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }
    private void space(LinearLayout col, int dp) {
        android.view.View v = new android.view.View(this);
        col.addView(v, new LinearLayout.LayoutParams(-1, dp));
    }

    private Bitmap backdrop(int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, w, h, Color.rgb(18, 18, 24), Color.rgb(12, 12, 15), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(120);
        p.setMaskFilter(new BlurMaskFilter(50, BlurMaskFilter.Blur.NORMAL));
        p.setColor(Color.argb(70, 226, 150, 80));
        Path ribbon = new Path();
        ribbon.moveTo(-100, h * 0.55f);
        ribbon.cubicTo(w * 0.3f, h * 0.2f, w * 0.7f, h * 0.5f, w + 100, h * 0.15f);
        c.drawPath(ribbon, p);
        return b;
    }
}
