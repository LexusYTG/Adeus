package com.lexus2026.adeux;

import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class MainActivity extends Activity {
    static final int BG = 0xFF05050A, ACENTO = 0xFF66C8DC, GRIS = 0xFF7A8896;
    float d;
    FrameLayout raiz;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        d = getResources().getDisplayMetrics().density;
        FrameLayout root = new FrameLayout(this);
        raiz = root;
        root.setBackgroundColor(BG);
        setContentView(root);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        root.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView t = new TextView(this);
        t.setText("A D E U S");
        t.setTextColor(ACENTO);
        t.setTextSize(34);
        t.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER);
        col.addView(t, lp(0, 0, 0, 36));

        col.addView(boton("Cargar simulación", ACENTO,
                () -> startActivity(new Intent(this, GameActivity.class))), lp(260, 48, 0, 14));
        col.addView(boton("Cortar conexión", GRIS, this::finish), lp(260, 48, 0, 0));

        TextView ojo = new TextView(this);
        ojo.setText("\uD83D\uDC41\u200D\uD83D\uDDE8");
        ojo.setTextSize(22);
        ojo.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF0B0F18);
        g.setStroke((int) (1.5f * d), GRIS);
        g.setShape(GradientDrawable.OVAL);
        ojo.setBackground(g);
        ojo.setOnClickListener(x -> startActivity(new Intent(this, GameActivity.class).putExtra("visitante", true)));
        FrameLayout.LayoutParams op = new FrameLayout.LayoutParams((int) (52 * d), (int) (52 * d), Gravity.BOTTOM | Gravity.START);
        op.leftMargin = (int) (20 * d);
        op.bottomMargin = (int) (20 * d);
        root.addView(ojo, op);

        View bicho = new IconoDepurar(this);
        GradientDrawable gb = new GradientDrawable();
        gb.setColor(0xFF0B0F18);
        gb.setStroke((int) (1.5f * d), GRIS);
        gb.setShape(GradientDrawable.OVAL);
        bicho.setBackground(gb);
        bicho.setAlpha(getSharedPreferences("adeus_depur", MODE_PRIVATE).getBoolean("depurar", false) ? 1f : 0.35f); bicho.setOnClickListener(x -> { android.content.SharedPreferences sp = getSharedPreferences("adeus_depur", MODE_PRIVATE); boolean on = !sp.getBoolean("depurar", false); sp.edit().putBoolean("depurar", on).apply(); bicho.setAlpha(on ? 1f : 0.35f); android.widget.Toast.makeText(this, on ? "Depuración: ON" : "Depuración: OFF", android.widget.Toast.LENGTH_SHORT).show(); });
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams((int) (52 * d), (int) (52 * d), Gravity.TOP | Gravity.END);
        bp.rightMargin = (int) (20 * d);
        bp.topMargin = (int) (20 * d);
        root.addView(bicho, bp);

        avisoInicial();
        insignia();
    }

    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN); }
    static final class IconoDepurar extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        IconoDepurar(Context c) { super(c); }

        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), u = Math.min(w, h) / 52f;
            float cx = w / 2f, cy = h / 2f;
            p.setColor(GRIS);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.8f * u);
            p.setStrokeCap(Paint.Cap.ROUND);
            for (int i = -1; i <= 1; i++) {
                cv.drawLine(cx - 7f * u, cy + i * 6f * u, cx - 13f * u, cy + i * 9f * u, p);
                cv.drawLine(cx + 7f * u, cy + i * 6f * u, cx + 13f * u, cy + i * 9f * u, p);
            }
            cv.drawLine(cx - 2.5f * u, cy - 11f * u, cx - 6f * u, cy - 16f * u, p);
            cv.drawLine(cx + 2.5f * u, cy - 11f * u, cx + 6f * u, cy - 16f * u, p);
            p.setColor(ACENTO);
            p.setStyle(Paint.Style.FILL);
            cv.drawOval(cx - 7f * u, cy - 4f * u, cx + 7f * u, cy + 15f * u, p);
            cv.drawCircle(cx, cy - 8f * u, 5f * u, p);
            p.setColor(0xFF0B0F18);
            p.setStrokeWidth(1.4f * u);
            p.setStyle(Paint.Style.STROKE);
            cv.drawLine(cx, cy - 3f * u, cx, cy + 15f * u, p);
        }
    }

    static final String URL_AVISO = "https://keepandroidopen.org/es/";
    static final String AVISO_CUERPO =
            "Google va a exigir que todo desarrollador esté registrado y verificado en su consola de desarrolladores "
          + "para que sus apps puedan instalarse en Android, incluso fuera de Play Store.\n\n"
          + "Adeus, igual que todas las apps desarrolladas por Lexus YTG, no cumple ni va a cumplir ese requisito: "
          + "me niego a registrarme ante Google por razones económicas, políticas y morales.\n\n"
          + "Qué significa para vos: desde el momento en que Google implemente por completo esa verificación, "
          + "Adeus y el resto de mis apps dejarán de poder instalarse de forma normal en tu teléfono.\n\n"
          + "Y no es solo un problema mío: cuando esa restricción esté en marcha, dejás de ser dueño de tu teléfono, "
          + "porque ya no decidís vos qué software puede correr en él.\n\n"
          + "Más información y cómo oponerte:";

    private void avisoInicial() {
        SharedPreferences sp = getSharedPreferences("adeus_prefs", MODE_PRIVATE);
        if (sp.getBoolean("aviso_apk_visto", false)) return;

        Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.setCancelable(false);

        LinearLayout caja = new LinearLayout(this);
        caja.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * d);
        caja.setPadding(pad, pad, pad, pad);
        GradientDrawable fondo = new GradientDrawable();
        fondo.setColor(0xFF0B0F18);
        fondo.setStroke((int) (1.5f * d), 0xFFE0A040);
        fondo.setCornerRadius(18 * d);
        caja.setBackground(fondo);

        TextView titulo = new TextView(this);
        titulo.setText("AVISO IMPORTANTE");
        titulo.setTextColor(0xFFE0A040);
        titulo.setTextSize(20);
        titulo.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        caja.addView(titulo, lp(0, 0, 0, 10));

        ScrollView sv = new ScrollView(this);
        LinearLayout interior = new LinearLayout(this);
        interior.setOrientation(LinearLayout.VERTICAL);
        TextView cuerpo = new TextView(this);
        cuerpo.setText(AVISO_CUERPO);
        cuerpo.setTextColor(0xFFD0D8E0);
        cuerpo.setTextSize(14);
        cuerpo.setLineSpacing(0f, 1.15f);
        interior.addView(cuerpo, lp(0, 0, 0, 8));
        TextView enlace = new TextView(this);
        enlace.setText(URL_AVISO);
        enlace.setTextColor(ACENTO);
        enlace.setTextSize(15);
        enlace.setPaintFlags(enlace.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
        enlace.setOnClickListener(x -> abrirAviso());
        interior.addView(enlace, lp(0, 0, 0, 0));
        sv.addView(interior);
        LinearLayout.LayoutParams svp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        svp.bottomMargin = (int) (14 * d);
        caja.addView(sv, svp);

        LinearLayout fila = new LinearLayout(this);
        fila.setOrientation(LinearLayout.HORIZONTAL);
        fila.setGravity(Gravity.END);
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams((int) (200 * d), (int) (44 * d));
        b1.rightMargin = (int) (12 * d);
        fila.addView(boton("Keep Android Open", ACENTO, this::abrirAviso), b1);
        fila.addView(boton("Entendido", 0xFFE0A040, () -> {
            sp.edit().putBoolean("aviso_apk_visto", true).apply();
            dlg.dismiss();
            insignia();
        }), new LinearLayout.LayoutParams((int) (160 * d), (int) (44 * d)));
        caja.addView(fila, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        dlg.setContentView(caja);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
            int ancho = (int) (getResources().getDisplayMetrics().widthPixels * 0.82f);
            int alto = (int) (getResources().getDisplayMetrics().heightPixels * 0.9f);
            w.setLayout(ancho, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setDimAmount(0.8f);
            caja.setMinimumHeight(0);
            caja.setLayoutParams(new FrameLayout.LayoutParams(ancho, alto));
        }
        dlg.show();
    }

    private View insignia;

    private void insignia() {
        if (insignia != null) return;
        if (!getSharedPreferences("adeus_prefs", MODE_PRIVATE).getBoolean("aviso_apk_visto", false)) return;
        TextView v = new TextView(this);
        v.setText("Keep Android Open");
        v.setTextColor(0xFFE0A040);
        v.setTextSize(12);
        v.setGravity(Gravity.CENTER);
        int ph = (int) (12 * d), pv = (int) (6 * d);
        v.setPadding(ph, pv, ph, pv);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF0B0F18);
        g.setStroke((int) (1.2f * d), 0xFFE0A040);
        g.setCornerRadius(14 * d);
        v.setBackground(g);
        v.setOnClickListener(x -> abrirAviso());
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.START);
        p.leftMargin = (int) (84 * d);
        p.bottomMargin = (int) (32 * d);
        raiz.addView(v, p);
        insignia = v;
    }

    private void abrirAviso() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(URL_AVISO)));
        } catch (ActivityNotFoundException ex) {
        }
    }

    private LinearLayout.LayoutParams lp(int w, int h, int l, int bottom) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                w == 0 ? ViewGroup.LayoutParams.WRAP_CONTENT : (int) (w * d),
                h == 0 ? ViewGroup.LayoutParams.WRAP_CONTENT : (int) (h * d));
        p.bottomMargin = (int) (bottom * d);
        return p;
    }

    private View boton(String txt, int color, Runnable r) {
        TextView v = new TextView(this);
        v.setText(txt);
        v.setTextColor(color);
        v.setTextSize(16);
        v.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF0B0F18);
        g.setStroke((int) (1.5f * d), color);
        g.setCornerRadius(24 * d);
        v.setBackground(g);
        v.setOnClickListener(x -> r.run());
        return v;
    }
}
