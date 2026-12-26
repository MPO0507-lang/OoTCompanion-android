package app.ootcompanion.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Leitura e escrita do env.txt (uma chave KEY=VALOR por linha) e validacao das opcoes. */
public final class EnvFile {
    private EnvFile() {}

    public static final class Parsed {
        public final Map<String, String> values = new LinkedHashMap<>();
        public final List<String> unknownKeys = new ArrayList<>();
        public final List<String> badLines = new ArrayList<>();
    }

    /** Gera o texto na ordem do catalogo; chaves sem valor nao sao gravadas. */
    public static String toText(Map<String, String> values, String profileName) {
        StringBuilder sb = new StringBuilder();
        sb.append("# OoT Companion - perfil: ").append(profileName == null ? "personalizado" : profileName).append('\n');
        for (Catalog.Option o : Catalog.options()) {
            String v = values.get(o.key);
            if (v != null && !v.isEmpty()) sb.append(o.key).append('=').append(v).append('\n');
        }
        return sb.toString();
    }

    public static Parsed parse(String text) {
        Parsed p = new Parsed();
        if (text == null) return p;
        for (String raw : text.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            int eq = line.indexOf('=');
            if (eq <= 0) { p.badLines.add(line); continue; }
            String k = line.substring(0, eq).trim();
            String v = line.substring(eq + 1).trim();
            Catalog.Option o = Catalog.find(k);
            if (o == null) { p.unknownKeys.add(k); continue; }
            if (!o.accepts(v)) { p.badLines.add(line); continue; }
            if (!v.isEmpty()) p.values.put(k, v);
        }
        return p;
    }

    /** Avisos sobre combinacoes que nao funcionam ou gastam demais para a RAM do aparelho (0 = desconhecida). */
    public static List<String> validate(Map<String, String> v, long deviceRamMb) {
        List<String> w = new ArrayList<>();
        if (has(v, "DM_OOT_FOG_AT_CUT") && !has(v, "DM_OOT_DRAW_DISTANCE"))
            w.add("A neblina no corte só vale com a distância de desenho definida.");
        if (has(v, "DM_VK_RAM_SAVER") && "0".equals(v.get("DM_MEM_FILEBACK")))
            w.add("O RAM saver precisa da memória apoiada em arquivo ligada.");
        if (has(v, "DM_VK_TEX_SOFT_LEVELS") && "0".equals(v.get("DM_VK_TEX_SOFT")))
            w.add("Os níveis das texturas suaves não valem com as texturas suaves desligadas.");
        boolean small = deviceRamMb > 0 && deviceRamMb < 11000;
        if (small) {
            if ("1".equals(v.get("DM_OOT_TEXTURE_POOL_X2"))) w.add("Pool de texturas em dobro gasta muita memória e este aparelho tem menos de 12 GB.");
            if ("1".equals(v.get("DM_OOT_MAX_RESOLUTION"))) w.add("Resolução 3D máxima gasta muita memória e este aparelho tem menos de 12 GB.");
            if ("2560x1440".equals(v.get("DM_WINDOW_SIZE"))) w.add("1440p num aparelho com menos de 12 GB provavelmente estoura a memória.");
            try {
                if (has(v, "DM_VK_IMG_LIMIT_MB") && Integer.parseInt(v.get("DM_VK_IMG_LIMIT_MB")) > 3072)
                    w.add("Cache de texturas acima de 3072 MiB deixa o Android matar o jogo em aparelhos de 8 GB.");
            } catch (NumberFormatException ignored) { }
        }
        for (Map.Entry<String, String> e : v.entrySet()) {
            Catalog.Option o = Catalog.find(e.getKey());
            if (o == null) w.add("Chave desconhecida: " + e.getKey());
            else if (!e.getValue().isEmpty() && !o.accepts(e.getValue())) w.add("Valor inválido em " + e.getKey() + ": " + e.getValue());
        }
        return w;
    }

    private static boolean has(Map<String, String> v, String k) {
        String x = v.get(k);
        return x != null && !x.isEmpty();
    }

    /** Aplica um perfil: zera tudo que o catalogo gerencia e grava so os valores do perfil. */
    public static Map<String, String> applyProfile(Catalog.Profile p) {
        Map<String, String> m = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : p.values.entrySet()) m.put(e.getKey(), e.getValue());
        return m;
    }

    /** Id do perfil cujos valores sao exatamente os atuais, ou null se for personalizado. */
    public static String matchProfile(Map<String, String> v) {
        Map<String, String> cur = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : v.entrySet()) if (e.getValue() != null && !e.getValue().isEmpty()) cur.put(e.getKey(), e.getValue());
        for (Catalog.Profile p : Catalog.profiles()) if (p.values.equals(cur)) return p.id;
        return null;
    }
}
