package app.ootcompanion.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Prontidao do aparelho para o Ocarina of Time via Banana Native (numeros do host e do catalogo dele). */
public final class Readiness {
    private Readiness() {}

    public enum Status { PASS, WARN, FAIL, UNKNOWN }
    public enum Verdict { NEED_DATA, BLOCKED, MAYBE, READY }

    public static final class Input {
        public long totalRamMb, availRamMb, freeStorageMb;
        public int sdk;
        public long vulkanVersion = -1;      // VK_MAKE_VERSION, -1 = nao informado
        public String hardware = "", model = "";
        public boolean lowMemory;
    }

    public static final class Row {
        public final String name, detail;
        public final Status status;
        public final boolean required;
        Row(String name, Status status, String detail, boolean required) { this.name = name; this.status = status; this.detail = detail; this.required = required; }
    }

    public static final class Report {
        public final List<Row> rows = new ArrayList<>();
        public Verdict verdict = Verdict.NEED_DATA;
        public String summary = "";
        public String recommendedProfile = "performance";
        public boolean isS24Fe;
    }

    public static final long RAM_COMFORT_MB = 11500;   // celulares de 12 GB (como o catalogo do Banana pede p/ jogos pesados)
    public static final long RAM_MIN_MB = 7000;        // abaixo disso nao ha como

    public static Report evaluate(Input in) {
        Report r = new Report();
        String model = in.model == null ? "" : in.model.toUpperCase(Locale.ROOT);
        r.isS24Fe = model.startsWith("SM-S721");
        String hw = in.hardware == null ? "" : in.hardware.toLowerCase(Locale.ROOT);
        boolean exynos = hw.contains("s5e") || hw.contains("exynos") || r.isS24Fe;

        // RAM total (obrigatorio)
        if (in.totalRamMb <= 0) r.rows.add(new Row("RAM total", Status.UNKNOWN, "não foi possível ler", true));
        else if (in.totalRamMb >= RAM_COMFORT_MB) r.rows.add(new Row("RAM total", Status.PASS, in.totalRamMb + " MB (o ideal para jogos pesados é 12 GB ou mais)", true));
        else if (in.totalRamMb >= RAM_MIN_MB) r.rows.add(new Row("RAM total", Status.WARN,
                in.totalRamMb + " MB: o jogo pede um heap de 6,2 GiB e o Android reserva uma parte; só cabe com o perfil Performance e ninguém mediu o Ocarina em 8 GB", true));
        else r.rows.add(new Row("RAM total", Status.FAIL, in.totalRamMb + " MB: abaixo do mínimo plausível (" + RAM_MIN_MB + " MB)", true));

        // RAM livre agora
        if (in.availRamMb <= 0) r.rows.add(new Row("RAM livre agora", Status.UNKNOWN, "não foi possível ler", false));
        else if (in.availRamMb >= 4000) r.rows.add(new Row("RAM livre agora", Status.PASS, in.availRamMb + " MB livres", false));
        else r.rows.add(new Row("RAM livre agora", Status.WARN, in.availRamMb + " MB livres: feche os apps em segundo plano antes de jogar" + (in.lowMemory ? " (o sistema já está com pouca memória)" : ""), false));

        // Android (obrigatorio): o Banana Native exige Android 13
        if (in.sdk >= 33) r.rows.add(new Row("Android", Status.PASS, "API " + in.sdk, true));
        else if (in.sdk <= 0) r.rows.add(new Row("Android", Status.UNKNOWN, "versão desconhecida", true));
        else r.rows.add(new Row("Android", Status.FAIL, "API " + in.sdk + ": o Banana Native exige Android 13 (API 33) ou mais novo", true));

        // Vulkan do sistema (obrigatorio saber)
        if (in.vulkanVersion < 0) r.rows.add(new Row("Vulkan do sistema", Status.UNKNOWN, "não informado pelo aparelho", false));
        else {
            long major = in.vulkanVersion >> 22, minor = (in.vulkanVersion >> 12) & 0x3FF;
            String v = major + "." + minor;
            if (major > 1 || (major == 1 && minor >= 3)) r.rows.add(new Row("Vulkan do sistema", Status.PASS, "Vulkan " + v, false));
            else r.rows.add(new Row("Vulkan do sistema", Status.WARN, "Vulkan " + v + ": o host exige 1.3; use um driver personalizado (aba Drivers)", false));
        }

        // GPU
        if (exynos) r.rows.add(new Row("GPU", Status.WARN,
                "Samsung Xclipse (Exynos): lê texturas BC, mas o Banana Native é focado em Adreno; o RADV para Xclipse (aba Drivers) é o caminho", false));

        // Armazenamento
        if (in.freeStorageMb <= 0) r.rows.add(new Row("Armazenamento livre", Status.UNKNOWN, "não foi possível ler", false));
        else if (in.freeStorageMb >= 60 * 1024) r.rows.add(new Row("Armazenamento livre", Status.PASS, (in.freeStorageMb / 1024) + " GB livres", false));
        else r.rows.add(new Row("Armazenamento livre", Status.WARN, (in.freeStorageMb / 1024) + " GB livres; preparar o jogo precisa de uns 2x o tamanho dele mais 10 GB (estimativa do nxnative)", false));

        boolean reqFail = false, reqUnknown = false, anyWarn = false;
        for (Row row : r.rows) {
            if (row.required && row.status == Status.FAIL) reqFail = true;
            if (row.required && row.status == Status.UNKNOWN) reqUnknown = true;
            if (row.status == Status.WARN) anyWarn = true;
        }
        if (reqFail) { r.verdict = Verdict.BLOCKED; r.summary = "BLOQUEADO: o aparelho não atende um requisito obrigatório."; }
        else if (reqUnknown) { r.verdict = Verdict.NEED_DATA; r.summary = "FALTAM MEDIDAS: não deu para ler algum requisito obrigatório."; }
        else if (anyWarn) { r.verdict = Verdict.MAYBE; r.summary = "POSSÍVEL, COM RESSALVAS: veja os avisos; use o perfil recomendado."; }
        else { r.verdict = Verdict.READY; r.summary = "PRONTO PARA TENTAR (isso não garante que o jogo rode bem)."; }

        if (in.totalRamMb > 0 && in.totalRamMb < RAM_MIN_MB + 250) r.recommendedProfile = "economy";   // abaixo de ~7,2 GB
        else if (in.totalRamMb > 0 && in.totalRamMb < RAM_COMFORT_MB) r.recommendedProfile = "performance";
        else if (in.totalRamMb >= RAM_COMFORT_MB) r.recommendedProfile = "balanced";
        else r.recommendedProfile = "performance";
        return r;
    }
}
