package de.promediasolutions.ideen;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Ideen an Claude: Idee sprechen (Android-Spracherkennung) oder tippen, an den Vault schicken.
 * Jede Idee wird eine Datei Inbox/JJJJ-MM-TT_HHMMSS_<stichworte>.md im Repo obsidian-vault (GitHub-API).
 * Ohne Netz bleibt sie in einer Warteschlange und geht beim nächsten Öffnen/Senden raus.
 */
public class MainActivity extends Activity {
    private static final int ROT = Color.parseColor("#FF3131");
    private static final int KARTE = Color.parseColor("#1C1C1C");
    private static final int GRAU = Color.parseColor("#9A9A9A");
    private static final int REQ_SPRACHE = 1;

    private SharedPreferences prefs;
    private EditText text;
    private TextView status;
    private LinearLayout verlauf;
    private Button senden;
    private final Set<String> bereiche = new LinkedHashSet<>();
    private final ArrayList<Button> chips = new ArrayList<>();
    private volatile boolean sendetGerade = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("ideen", MODE_PRIVATE);
        bereiche.add("business");
        setContentView(baueOberflaeche());
        text.setText(prefs.getString("entwurf", ""));
        aktualisiereButton();
        zeigeVerlauf();
        if (prefs.getString("token", "").isEmpty()) einstellungen();
    }

    @Override
    protected void onResume() {
        super.onResume();
        abarbeiten(false);
    }

    // ------------------------------------------------------------------ Oberfläche

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private GradientDrawable form(int farbe, int radius, int rand) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(farbe);
        g.setCornerRadius(dp(radius));
        if (rand != 0) g.setStroke(dp(2), rand);
        return g;
    }

    private View baueOberflaeche() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(20), dp(16), dp(16));

        LinearLayout kopf = new LinearLayout(this);
        kopf.setGravity(Gravity.CENTER_VERTICAL);
        TextView titel = new TextView(this);
        titel.setText("💡 Ideen");
        titel.setTextColor(Color.WHITE);
        titel.setTextSize(24);
        titel.setTypeface(Typeface.DEFAULT_BOLD);
        kopf.addView(titel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button zahnrad = new Button(this);
        zahnrad.setText("⚙");
        zahnrad.setTextSize(22);
        zahnrad.setTextColor(GRAU);
        zahnrad.setBackgroundColor(Color.TRANSPARENT);
        zahnrad.setOnClickListener(v -> einstellungen());
        kopf.addView(zahnrad, new LinearLayout.LayoutParams(dp(56), dp(48)));
        root.addView(kopf);

        text = new EditText(this);
        text.setHint("Idee sprechen oder tippen …");
        text.setHintTextColor(GRAU);
        text.setTextColor(Color.WHITE);
        text.setTextSize(18);
        text.setGravity(Gravity.TOP);
        text.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        text.setBackground(form(KARTE, 14, Color.parseColor("#333333")));
        text.setPadding(dp(14), dp(14), dp(14), dp(14));
        text.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {
                prefs.edit().putString("entwurf", s.toString()).apply();
                aktualisiereButton();
            }
        });
        LinearLayout.LayoutParams lpText = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        lpText.topMargin = dp(8);
        root.addView(text, lpText);

        LinearLayout chipZeile = new LinearLayout(this);
        String[][] defs = {{"business", "Business"}, {"privat", "Privat"}, {"dringend", "Dringend"}};
        for (String[] d : defs) {
            Button c = new Button(this);
            c.setText(d[1]);
            c.setTag(d[0]);
            c.setAllCaps(false);
            c.setTextSize(16);
            c.setOnClickListener(v -> waehleBereich((String) v.getTag()));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1);
            lp.setMargins(dp(3), 0, dp(3), 0);
            chipZeile.addView(c, lp);
            chips.add(c);
        }
        LinearLayout.LayoutParams lpChips = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpChips.topMargin = dp(12);
        root.addView(chipZeile, lpChips);
        zeigeChips();

        LinearLayout aktionen = new LinearLayout(this);
        aktionen.setGravity(Gravity.CENTER_VERTICAL);
        Button mic = new Button(this);
        mic.setText("🎙");
        mic.setTextSize(30);
        mic.setTextColor(ROT);
        mic.setBackground(form(KARTE, 40, ROT));
        mic.setOnClickListener(v -> sprechen());
        aktionen.addView(mic, new LinearLayout.LayoutParams(dp(80), dp(80)));
        senden = new Button(this);
        senden.setText("An Claude senden");
        senden.setAllCaps(false);
        senden.setTextSize(19);
        senden.setTypeface(Typeface.DEFAULT_BOLD);
        senden.setTextColor(Color.WHITE);
        senden.setBackground(form(ROT, 14, 0));
        senden.setOnClickListener(v -> senden());
        LinearLayout.LayoutParams lpSenden = new LinearLayout.LayoutParams(0, dp(64), 1);
        lpSenden.leftMargin = dp(12);
        aktionen.addView(senden, lpSenden);
        LinearLayout.LayoutParams lpAkt = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpAkt.topMargin = dp(12);
        root.addView(aktionen, lpAkt);

        status = new TextView(this);
        status.setTextColor(GRAU);
        status.setTextSize(15);
        status.setPadding(dp(2), dp(10), dp(2), dp(4));
        root.addView(status);

        TextView ueber = new TextView(this);
        ueber.setText("Zuletzt gesendet");
        ueber.setTextColor(GRAU);
        ueber.setTypeface(Typeface.DEFAULT_BOLD);
        ueber.setPadding(dp(2), dp(8), 0, dp(6));
        root.addView(ueber);

        ScrollView scroll = new ScrollView(this);
        verlauf = new LinearLayout(this);
        verlauf.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(verlauf);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(170)));
        return root;
    }

    private void waehleBereich(String b) {
        if (b.equals("dringend")) {
            if (!bereiche.remove(b)) bereiche.add(b);
        } else {
            bereiche.remove("business");
            bereiche.remove("privat");
            bereiche.add(b);
        }
        zeigeChips();
    }

    private void zeigeChips() {
        for (Button c : chips) {
            boolean an = bereiche.contains((String) c.getTag());
            c.setBackground(form(an ? Color.WHITE : KARTE, 12, an ? 0 : Color.parseColor("#333333")));
            c.setTextColor(an ? Color.parseColor("#111111") : GRAU);
        }
    }

    private void aktualisiereButton() {
        boolean an = !text.getText().toString().trim().isEmpty();
        senden.setEnabled(an);
        senden.setAlpha(an ? 1f : 0.4f);
    }

    private void setStatus(String s, int farbe) {
        status.setText(s);
        status.setTextColor(farbe);
    }

    // ------------------------------------------------------------------ Sprache

    private void sprechen() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE");
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, "Idee sprechen …");
        try {
            startActivityForResult(i, REQ_SPRACHE);
        } catch (ActivityNotFoundException e) {
            setStatus("Keine Spracherkennung gefunden. Bitte das Mikrofon der Tastatur nutzen.", Color.parseColor("#FF7B7B"));
            text.requestFocus();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_SPRACHE || res != RESULT_OK || data == null) return;
        ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (r == null || r.isEmpty()) return;
        String satz = r.get(0).trim();
        if (satz.isEmpty()) return;
        satz = satz.substring(0, 1).toUpperCase(Locale.GERMAN) + satz.substring(1);
        if (!satz.matches(".*[.!?]$")) satz += ".";
        String alt = text.getText().toString().trim();
        text.setText(alt.isEmpty() ? satz : alt + " " + satz);
        text.setSelection(text.getText().length());
        setStatus("Weiter sprechen: nochmal 🎙 tippen. Fertig: senden.", GRAU);
    }

    // ------------------------------------------------------------------ Senden

    static String slug(String t) {
        String s = t.toLowerCase(Locale.GERMAN).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
                .replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        String[] teile = s.split("-");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(6, teile.length); i++) {
            if (teile[i].isEmpty()) continue;
            if (sb.length() > 0) sb.append('-');
            sb.append(teile[i]);
        }
        return sb.length() == 0 ? "idee" : sb.toString();
    }

    private void senden() {
        String inhalt = text.getText().toString().trim();
        if (inhalt.isEmpty()) return;
        LocalDateTime jetzt = LocalDateTime.now();
        String name = jetzt.format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss")) + "_" + slug(inhalt) + ".md";
        String md = "---\nstatus: neu\nerstellt: " + Instant.now() + "\nbereich: [" + String.join(", ", bereiche)
                + "]\nquelle: ideen-app-android\n---\n\n" + inhalt + "\n";
        try {
            JSONObject e = new JSONObject();
            e.put("name", name);
            e.put("md", md);
            e.put("vorschau", inhalt.length() > 80 ? inhalt.substring(0, 80) + " …" : inhalt);
            e.put("zeit", jetzt.format(DateTimeFormatter.ofPattern("dd.MM. HH:mm")));
            JSONArray q = lade("queue");
            q.put(e);
            prefs.edit().putString("queue", q.toString()).apply();
        } catch (Exception ex) {
            setStatus("Fehler beim Speichern: " + ex.getMessage(), Color.parseColor("#FF7B7B"));
            return;
        }
        text.setText("");
        prefs.edit().remove("entwurf").apply();
        zeigeVerlauf();
        abarbeiten(true);
    }

    private JSONArray lade(String key) {
        try {
            return new JSONArray(prefs.getString(key, "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    /** Arbeitet die Warteschlange im Hintergrund ab. */
    private void abarbeiten(boolean meldeErfolg) {
        if (sendetGerade || lade("queue").length() == 0) return;
        String token = prefs.getString("token", "");
        if (token.isEmpty()) {
            setStatus("Gespeichert. Bitte einmal ⚙ einrichten, dann geht es raus.", Color.parseColor("#FF7B7B"));
            return;
        }
        sendetGerade = true;
        if (meldeErfolg) setStatus("Sende …", GRAU);
        new Thread(() -> {
            String fehler = null;
            JSONArray q = lade("queue");
            JSONArray rest = new JSONArray();
            for (int i = 0; i < q.length(); i++) {
                JSONObject e = q.optJSONObject(i);
                if (fehler != null) { rest.put(e); continue; }
                try {
                    int code = hochladen(token, e.getString("name"), e.getString("md"), e.getString("vorschau"));
                    if (code == 201 || code == 200 || code == 422) merkeVerlauf(e);
                    else { rest.put(e); fehler = fehlertext(code); }
                } catch (Exception ex) {
                    rest.put(e);
                    fehler = "Kein Netz: Idee ist gespeichert und geht beim nächsten Öffnen raus.";
                }
            }
            prefs.edit().putString("queue", rest.toString()).apply();
            final String f = fehler;
            runOnUiThread(() -> {
                sendetGerade = false;
                zeigeVerlauf();
                if (f != null) setStatus(f, Color.parseColor("#FF7B7B"));
                else if (meldeErfolg) setStatus("✓ Bei Claude angekommen.", Color.parseColor("#5FD38A"));
            });
        }).start();
    }

    private String fehlertext(int code) {
        if (code == 401 || code == 403) return "Schlüssel ungültig oder ohne Schreibrecht. ⚙ prüfen. Idee ist gespeichert.";
        if (code == 404) return "Repository nicht gefunden. ⚙ prüfen. Idee ist gespeichert.";
        return "GitHub-Fehler " + code + ". Idee ist gespeichert und geht später raus.";
    }

    private int hochladen(String token, String name, String md, String vorschau) throws Exception {
        String repo = prefs.getString("repo", "reneschauspiel/obsidian-vault").trim();
        String ordner = prefs.getString("ordner", "Inbox").trim().replaceAll("^/|/$", "");
        StringBuilder pfad = new StringBuilder();
        for (String teil : (ordner + "/" + name).split("/")) {
            if (pfad.length() > 0) pfad.append('/');
            pfad.append(URLEncoder.encode(teil, "UTF-8").replace("+", "%20"));
        }
        HttpURLConnection c = (HttpURLConnection) new URL("https://api.github.com/repos/" + repo + "/contents/" + pfad).openConnection();
        c.setRequestMethod("PUT");
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setDoOutput(true);
        c.setRequestProperty("Authorization", "Bearer " + token);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        JSONObject body = new JSONObject();
        body.put("message", "Idee: " + vorschau);
        body.put("content", Base64.encodeToString(md.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
        try (OutputStream o = c.getOutputStream()) {
            o.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }
        int code = c.getResponseCode();
        try (InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream()) {
            if (in != null) while (in.read() != -1) { /* Antwort leeren */ }
        } catch (Exception ignored) { }
        c.disconnect();
        return code;
    }

    private synchronized void merkeVerlauf(JSONObject e) {
        JSONArray alt = lade("verlauf");
        JSONArray neu = new JSONArray();
        neu.put(e.optString("vorschau") + "\n" + e.optString("zeit") + " · ✓ bei Claude");
        for (int i = 0; i < alt.length() && neu.length() < 15; i++) neu.put(alt.optString(i));
        prefs.edit().putString("verlauf", neu.toString()).apply();
    }

    private void zeigeVerlauf() {
        verlauf.removeAllViews();
        JSONArray q = lade("queue");
        for (int i = 0; i < q.length(); i++) {
            JSONObject e = q.optJSONObject(i);
            eintrag(e.optString("vorschau") + "\n" + e.optString("zeit") + " · ⏳ wartet auf Netz");
        }
        JSONArray v = lade("verlauf");
        for (int i = 0; i < v.length(); i++) eintrag(v.optString(i));
    }

    private void eintrag(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(Color.WHITE);
        t.setTextSize(14);
        t.setBackground(form(KARTE, 12, 0));
        t.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        verlauf.addView(t, lp);
    }

    // ------------------------------------------------------------------ Einstellungen

    private void einstellungen() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(20), dp(8), dp(20), 0);
        TextView hinweis = new TextView(this);
        hinweis.setText("GitHub-Schlüssel (fine-grained, nur Repo obsidian-vault, Contents: Read and write). Bleibt nur auf diesem Handy.");
        hinweis.setTextSize(13);
        l.addView(hinweis);
        EditText token = new EditText(this);
        token.setHint("github_pat_…");
        token.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        token.setText(prefs.getString("token", ""));
        l.addView(token);
        EditText repo = new EditText(this);
        repo.setText(prefs.getString("repo", "reneschauspiel/obsidian-vault"));
        l.addView(repo);
        EditText ordner = new EditText(this);
        ordner.setText(prefs.getString("ordner", "Inbox"));
        l.addView(ordner);
        new AlertDialog.Builder(this)
                .setTitle("Verbindung zu deinem Vault")
                .setView(l)
                .setPositiveButton("Speichern", (d, w) -> {
                    prefs.edit()
                            .putString("token", token.getText().toString().trim())
                            .putString("repo", repo.getText().toString().trim())
                            .putString("ordner", ordner.getText().toString().trim())
                            .apply();
                    setStatus("Gespeichert.", Color.parseColor("#5FD38A"));
                    abarbeiten(true);
                })
                .setNegativeButton("Abbrechen", null)
                .show();
    }
}
