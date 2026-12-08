package com.lexus2026.adeux;

import android.os.Bundle;
import com.badlogic.gdx.backends.android.AndroidApplication;
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration;
import com.lexus2026.adeux.logica.Adeus;

public class GameActivity extends AndroidApplication {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        com.badlogic.gdx.utils.GdxNativesLoader.load();
        AndroidApplicationConfiguration cfg = new AndroidApplicationConfiguration();
        cfg.useGL30 = true;
        cfg.useImmersiveMode = true;
        cfg.useAccelerometer = false;
        cfg.useCompass = false;
        cfg.useGyroscope = false;
        Adeus juego = new Adeus(getIntent().getBooleanExtra("visitante", false));
        juego.depurarHab = getSharedPreferences("adeus_depur", MODE_PRIVATE).getBoolean("depurar", false);
        initialize(juego, cfg);
    }
}
