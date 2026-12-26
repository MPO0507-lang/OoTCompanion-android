package app.ootcompanion;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.FeatureInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import app.ootcompanion.core.Catalog;
import app.ootcompanion.core.DriverCheck;
import app.ootcompanion.core.EnvFile;
import app.ootcompanion.core.Readiness;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Companheiro do Banana Native para o Ocarina of Time: prontidao, perfis/opcoes e conferencia de drivers. */
public class MainActivity extends Activity {
    private static final int REQ_DRIVER = 41;
    private static final String BANANA = "dev.bananative.app";
    private static final String OFFICIAL = "git.eden-emu.dev/Wick3dPhant0m/BananaNative/releases";
    private static final int GREEN = 0xFF4CAF50, AMBER = 0xFFFFC107, RED = 0xFFF44336, GREY = 0xFF9E9E9E, WHITE = 0xFFFFFFFF;

    private SharedPreferences prefs;
    private LinearLayout content;
    private final Map<String, String> values = new LinkedHashMap<>();
    private Readiness.Report readiness;
    private long deviceRamMb;
    private boolean building;
    private TextView driverOut;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("oot", MODE_PRIVATE);
        readiness = Readiness.evaluate(collect());
        deviceRamMb = readiness.rows.isEmpty() ? 0 : collect().totalRamMb;

        String saved = prefs.getString("env", null);
        if (saved != null) {
            values.putAll(EnvFile.parse(saved).values);
        } else {
            // primeira abertura: ja aplica o perfil recomendado para este aparelho
            values.putAll(EnvFile.applyProfile(Catalog.profile(readiness.recommendedProfile)));
            save();
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF101820);

        HorizontalScrollView bar = new HorizontalScrollView(this);
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(dp(8), dp(30), dp(8), dp(4));
        tabs.addView(tabButton("Prontidão", new View.OnClickListener() { public void onClick(View v) { showReadiness(); } }));
        tabs.addView(tabButton("Perfis e opções", new View.OnClickListener() { public void onClick(View v) { showProfiles(); } }));
        tabs.addView(tabButton("Drivers", new View.OnClickListener() { public void onClick(View v) { showDrivers(); } }));
        tabs.addView(tabButton("Banana Native", new View.OnClickListener() { public void onClick(View v) { showBanana(); } }));
        bar.addView(tabs);
        root.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView scroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(8), dp(16), dp(32));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);

        showReadiness();
    }

    // ------------------------------------------------------------------ utilidades
    private int dp(int v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }

    private TextView text(String s, int sp, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(4), 0, dp(4));
        return t;
    }

    private Button tabButton(String label, View.OnClickListener l) {
        Button bt = new Button(this);
        bt.setText(label);
        bt.setAllCaps(false);
        bt.setOnClickListener(l);
        return bt;
    }

    private Button action(String label, View.OnClickListener l) {
        Button bt = tabButton(label, l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        bt.setLayoutParams(lp);
        return bt;
    }

    private void page(String title, String intro) {
        content.removeAllViews();
        content.addView(text(title, 22, true, WHITE));
        if (intro != null) content.addView(text(intro, 14, false, 0xFFB0BEC5));
    }

    private int colorOf(Readiness.Status s) {
        switch (s) {
            case PASS: return GREEN;
            case WARN: return AMBER;
            case FAIL: return RED;
            default: return GREY;
        }
    }

    private String tag(Readiness.Status s) {
        switch (s) {
            case PASS: return "[OK] ";
            case WARN: return "[!] ";
            case FAIL: return "[X] ";
            default: return "[?] ";
        }
    }

    private void save() {
        Catalog.Profile cur = null;
        String id = EnvFile.matchProfile(values);
        if (id != null) cur = Catalog.profile(id);
        prefs.edit().putString("env", EnvFile.toText(values, cur == null ? null : cur.name)).apply();
    }

    private String currentEnvText() {
        String id = EnvFile.matchProfile(values);
        return EnvFile.toText(values, id == null ? null : Catalog.profile(id).name);
    }

    // ------------------------------------------------------------------ medidas do aparelho
    private Readiness.Input collect() {
        Readiness.Input in = new Readiness.Input();
        try {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            in.totalRamMb = mi.totalMem >> 20;
            in.availRamMb = mi.availMem >> 20;
            in.lowMemory = mi.lowMemory;
        } catch (Exception ignored) { }
        long ma = memAvailableMb();
        if (ma > 0) in.availRamMb = ma;
        in.sdk = Build.VERSION.SDK_INT;
        in.model = Build.MODEL == null ? "" : Build.MODEL;
        in.hardware = (Build.HARDWARE == null ? "" : Build.HARDWARE) + (Build.VERSION.SDK_INT >= 31 && Build.SOC_MODEL != null ? " " + Build.SOC_MODEL : "");
        try {
            FeatureInfo[] fs = getPackageManager().getSystemAvailableFeatures();
            if (fs != null) for (FeatureInfo f : fs) if (f != null && "android.hardware.vulkan.version".equals(f.name)) in.vulkanVersion = f.version;
        } catch (Exception ignored) { }
        try {
            StatFs st = new StatFs(Environment.getDataDirectory().getPath());
            in.freeStorageMb = st.getAvailableBytes() >> 20;
        } catch (Exception ignored) { }
        return in;
    }

    private long memAvailableMb() {
        try (BufferedReader r = new BufferedReader(new FileReader("/proc/meminfo"))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("MemAvailable:")) {
                    String[] p = line.trim().split("\\s+");
                    return Long.parseLong(p[1]) / 1024;
                }
            }
        } catch (Exception ignored) { }
        return 0;
    }

    // ------------------------------------------------------------------ Prontidão
    private void showReadiness() {
        readiness = Readiness.evaluate(collect());
        page("Prontidão do aparelho", "Modelo: " + Build.MODEL + (readiness.isS24Fe ? "  (Galaxy S24 FE reconhecido)" : "")
                + "\nOs requisitos vêm do Banana Native e do host do jogo; o Ocarina ainda é \"bring-up\" e não tem requisito de RAM medido.");

        int vc = readiness.verdict == Readiness.Verdict.READY ? GREEN : readiness.verdict == Readiness.Verdict.BLOCKED ? RED
                : readiness.verdict == Readiness.Verdict.MAYBE ? AMBER : GREY;
        content.addView(text(readiness.summary, 17, true, vc));
        for (Readiness.Row r : readiness.rows) {
            content.addView(text(tag(r.status) + r.name + (r.required ? "  (obrigatório)" : ""), 16, true, colorOf(r.status)));
            content.addView(text(r.detail, 13, false, 0xFFCFD8DC));
        }
        final Catalog.Profile rec = Catalog.profile(readiness.recommendedProfile);
        content.addView(text("Perfil recomendado: " + rec.name, 16, true, WHITE));
        content.addView(text(rec.summary, 13, false, 0xFFCFD8DC));
        content.addView(action("Aplicar o perfil recomendado", new View.OnClickListener() {
            public void onClick(View v) {
                values.clear();
                values.putAll(EnvFile.applyProfile(rec));
                save();
                Toast.makeText(MainActivity.this, "Perfil aplicado: " + rec.name, Toast.LENGTH_SHORT).show();
                showProfiles();
            }
        }));
        content.addView(action("Atualizar medidas", new View.OnClickListener() { public void onClick(View v) { showReadiness(); } }));
    }

    // ------------------------------------------------------------------ Perfis e opções
    private void showProfiles() {
        page("Perfis e opções", "Escolha um perfil ou ajuste cada opção. Depois copie o env.txt e aplique no Banana Native (aba Banana Native explica como).");
        building = true;

        final List<Catalog.Profile> ps = Catalog.profiles();
        List<String> names = new ArrayList<>();
        for (Catalog.Profile p : ps) names.add(p.name);
        names.add("Personalizado");
        final Spinner ps1 = new Spinner(this);
        ps1.setAdapter(spinnerAdapter(names.toArray(new String[0])));
        String cur = EnvFile.matchProfile(values);
        int sel = names.size() - 1;
        for (int i = 0; i < ps.size(); i++) if (ps.get(i).id.equals(cur)) sel = i;
        ps1.setSelection(sel);
        content.addView(ps1);
        final TextView summary = text(sel < ps.size() ? ps.get(sel).summary : "Combinação própria de opções.", 13, false, 0xFFCFD8DC);
        content.addView(summary);
        ps1.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                if (building || pos >= ps.size()) return;
                Catalog.Profile pr = ps.get(pos);
                if (pr.id.equals(EnvFile.matchProfile(values))) return;
                values.clear();
                values.putAll(EnvFile.applyProfile(pr));
                save();
                showProfiles();
            }
            public void onNothingSelected(AdapterView<?> p) { }
        });

        List<String> warns = EnvFile.validate(values, deviceRamMb);
        for (String w : warns) content.addView(text("Atenção: " + w, 13, true, AMBER));

        Catalog.Area last = null;
        for (final Catalog.Option o : Catalog.options()) {
            if (o.area != last) { last = o.area; content.addView(text(o.area.title, 18, true, 0xFF80CBC4)); }
            content.addView(text(o.label + (o.restart ? "  (reinicia o jogo)" : "") + (o.inferred ? "  (experimental)" : ""), 15, true, WHITE));
            content.addView(text(o.help, 12, false, 0xFFB0BEC5));
            Spinner sp = new Spinner(this);
            sp.setAdapter(spinnerAdapter(o.labels));
            sp.setSelection(o.indexOf(values.get(o.key)));
            sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                    if (building) return;
                    String nv = o.values[pos];
                    String old = values.get(o.key) == null ? "" : values.get(o.key);
                    if (nv.equals(old)) return;
                    if (nv.isEmpty()) values.remove(o.key); else values.put(o.key, nv);
                    save();
                    showProfiles();
                }
                public void onNothingSelected(AdapterView<?> p) { }
            });
            content.addView(sp);
            String cv = values.get(o.key);
            if (cv != null && !cv.isEmpty() && !o.warn.isEmpty()) content.addView(text(o.warn, 12, false, AMBER));
        }

        content.addView(text("env.txt atual", 18, true, 0xFF80CBC4));
        content.addView(text(currentEnvText(), 12, false, 0xFFE0E0E0));
        content.addView(action("Copiar env.txt", new View.OnClickListener() {
            public void onClick(View v) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("env.txt", currentEnvText()));
                Toast.makeText(MainActivity.this, "env.txt copiado", Toast.LENGTH_SHORT).show();
            }
        }));
        content.addView(action("Compartilhar env.txt", new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_TEXT, currentEnvText());
                startActivity(Intent.createChooser(i, "Compartilhar env.txt"));
            }
        }));
        content.addView(action("Colar env.txt da área de transferência", new View.OnClickListener() {
            public void onClick(View v) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                ClipData cd = cm.getPrimaryClip();
                if (cd == null || cd.getItemCount() == 0) { Toast.makeText(MainActivity.this, "Área de transferência vazia", Toast.LENGTH_SHORT).show(); return; }
                EnvFile.Parsed pa = EnvFile.parse(String.valueOf(cd.getItemAt(0).coerceToText(MainActivity.this)));
                values.clear();
                values.putAll(pa.values);
                save();
                Toast.makeText(MainActivity.this, pa.values.size() + " opções lidas; ignoradas: " + (pa.unknownKeys.size() + pa.badLines.size()), Toast.LENGTH_LONG).show();
                showProfiles();
            }
        }));
        building = false;
    }

    private ArrayAdapter<String> spinnerAdapter(String[] items) {
        ArrayAdapter<String> a = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, items);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        return a;
    }

    // ------------------------------------------------------------------ Drivers
    private void showDrivers() {
        page("Drivers de GPU", "Confere um pacote de driver (.zip) antes de você importá-lo no Banana Native: meta.json, biblioteca ARM64, versão do Android, "
                + "limites de tamanho e o hash SHA-256. Nada é instalado nem executado aqui.");
        content.addView(action("Escolher um driver (.zip)", new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                i.putExtra(Intent.EXTRA_MIME_TYPES, new String[] { "application/zip", "application/x-zip-compressed", "application/octet-stream" });
                startActivityForResult(i, REQ_DRIVER);
            }
        }));
        driverOut = text("Nenhum driver conferido ainda.", 14, false, 0xFFCFD8DC);
        content.addView(driverOut);
        content.addView(text("Como usar depois", 18, true, 0xFF80CBC4));
        content.addView(text("1. Se o resultado for OK, abra o Banana Native.\n2. Na página do Ocarina, em Game settings, escolha GPU driver e importe o mesmo .zip.\n"
                + "3. Se o jogo não abrir ou travar, volte para o driver do sistema.\nO driver roda dentro do processo do jogo, então só use pacotes de fonte confiável.", 13, false, 0xFFCFD8DC));
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_DRIVER || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        if (driverOut == null) showDrivers();
        driverOut.setText("Conferindo...");
        final int sdk = Build.VERSION.SDK_INT;
        new Thread(new Runnable() {
            public void run() {
                String out;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new java.io.IOException("não foi possível abrir o arquivo");
                    DriverCheck.Result r = DriverCheck.inspect(in, sdk, new DriverCheck.Limits());
                    out = describe(r);
                } catch (Exception e) {
                    out = "Falha ao ler o arquivo: " + e.getMessage();
                }
                final String shown = out;
                runOnUiThread(new Runnable() { public void run() { if (driverOut != null) driverOut.setText(shown); } });
            }
        }).start();
    }

    private String describe(DriverCheck.Result r) {
        StringBuilder sb = new StringBuilder();
        sb.append(r.ok ? "[OK] Pacote aceito\n" : "[X] Pacote recusado\n");
        if (!r.name.isEmpty()) sb.append("Nome: ").append(r.name).append('\n');
        if (!r.author.isEmpty()) sb.append("Autor: ").append(r.author).append('\n');
        if (!r.driverVersion.isEmpty()) sb.append("Driver: ").append(r.driverVersion).append('\n');
        if (!r.libraryName.isEmpty()) sb.append("Biblioteca: ").append(r.libraryName).append('\n');
        sb.append("Exige Android API ").append(r.minApi).append(" | arquivos: ").append(r.files)
          .append(" | zip ").append(r.zipBytes >> 20).append(" MB, descompactado ").append(r.unpackedBytes >> 20).append(" MB\n");
        if (r.sha256 != null) sb.append("SHA-256: ").append(r.sha256).append('\n');
        for (String e : r.errors) sb.append("ERRO: ").append(e).append('\n');
        for (String w : r.warnings) sb.append("Aviso: ").append(w).append('\n');
        return sb.toString();
    }

    // ------------------------------------------------------------------ Banana Native
    private void showBanana() {
        page("Banana Native", "O jogo roda dentro do Banana Native; este app só prepara as opções e confere o aparelho e os drivers.");
        String info;
        try {
            android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(BANANA, 0);
            info = "[OK] Banana Native instalado (versão " + pi.versionName + ")";
            content.addView(text(info, 16, true, GREEN));
            content.addView(action("Abrir o Banana Native", new View.OnClickListener() {
                public void onClick(View v) {
                    Intent li = getPackageManager().getLaunchIntentForPackage(BANANA);
                    if (li != null) startActivity(li);
                }
            }));
        } catch (PackageManager.NameNotFoundException e) {
            content.addView(text("[!] Banana Native não está instalado.", 16, true, AMBER));
            content.addView(text("Baixe só da página oficial (" + OFFICIAL + "). O app pede acesso a todos os arquivos e à instalação de outros apps, "
                    + "e o mantenedor mudou em novembro de 2026: confira a origem antes de instalar.", 13, false, 0xFFCFD8DC));
        }
        content.addView(text("Como aplicar o perfil", 18, true, 0xFF80CBC4));
        content.addView(text("1. Em Perfis e opções, escolha o perfil (no S24 FE, comece pelo Performance).\n"
                + "2. No Banana Native, abra a página do Ocarina e use Game settings para as opções comuns (resolução, limite de quadros, RAM saver, GPU driver).\n"
                + "3. As demais chaves (DM_...) ficam em Settings > Advanced; ative Show developer options para vê-las e digite o valor da lista abaixo.\n"
                + "4. Se o Android fechar o jogo, troque para o perfil Economia extrema de RAM.", 13, false, 0xFFCFD8DC));
        content.addView(text("Valores do perfil atual", 18, true, 0xFF80CBC4));
        StringBuilder sb = new StringBuilder();
        for (Catalog.Option o : Catalog.options()) {
            String v = values.get(o.key);
            if (v != null && !v.isEmpty()) sb.append(o.label).append("\n    ").append(o.key).append(" = ").append(v).append("  (").append(o.labels[o.indexOf(v)]).append(")\n");
        }
        content.addView(text(sb.length() == 0 ? "Nenhuma chave: vale o padrão do host." : sb.toString(), 12, false, 0xFFE0E0E0));
    }
}
