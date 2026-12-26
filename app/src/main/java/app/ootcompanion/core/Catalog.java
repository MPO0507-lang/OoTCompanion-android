package app.ootcompanion.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Catalogo de opcoes e perfis. As chaves (DM_*) sao as do host nxnative/Banana Native para o
 * Ocarina of Time (v131072); o significado de cada uma vem das tabelas internas do proprio Banana Native.
 * Valor vazio ("") = nao gravar a chave (vale o padrao do host).
 */
public final class Catalog {
    private Catalog() {}

    public enum Type { CHOICE, TOGGLE }

    public enum Area {
        GRAPHICS("Gráficos"), PERFORMANCE("Desempenho"), MEMORY("Memória"), GAME("Jogo");
        public final String title;
        Area(String t) { title = t; }
    }

    public static final class Option {
        public final String key, label, help, warn;
        public final Area area;
        public final Type type;
        public final String[] values, labels;
        public final boolean restart;
        /** true quando o nome da chave foi deduzido e nao confirmado. */
        public final boolean inferred;

        Option(String key, Area area, Type type, String label, String help, String warn, boolean restart,
               boolean inferred, String[] values, String[] labels) {
            this.key = key; this.area = area; this.type = type; this.label = label; this.help = help;
            this.warn = warn; this.restart = restart; this.inferred = inferred; this.values = values; this.labels = labels;
        }

        public boolean accepts(String v) {
            if (v == null) return false;
            for (String x : values) if (x.equals(v)) return true;
            return false;
        }

        public int indexOf(String v) {
            for (int i = 0; i < values.length; i++) if (values[i].equals(v == null ? "" : v)) return i;
            return 0;
        }
    }

    public static final class Profile {
        public final String id, name, summary;
        public final Map<String, String> values;
        Profile(String id, String name, String summary, Map<String, String> values) {
            this.id = id; this.name = name; this.summary = summary;
            this.values = Collections.unmodifiableMap(values);
        }
    }

    private static final List<Option> OPTIONS = new ArrayList<>();
    private static final Map<String, Option> BY_KEY = new LinkedHashMap<>();
    private static final List<Profile> PROFILES = new ArrayList<>();

    private static void add(Option o) { OPTIONS.add(o); BY_KEY.put(o.key, o); }

    private static Option build(String key, Area area, Type type, String label, String help, String warn,
                                boolean restart, boolean inferred, String... pairs) {
        int n = pairs.length / 2 + 1;
        String[] v = new String[n], l = new String[n];
        v[0] = ""; l[0] = "Padrão do jogo";
        for (int i = 0; i < pairs.length; i += 2) { v[i / 2 + 1] = pairs[i]; l[i / 2 + 1] = pairs[i + 1]; }
        return new Option(key, area, type, label, help, warn, restart, inferred, v, l);
    }

    private static void choice(String key, Area a, String label, String help, String warn, boolean restart, String... pairs) {
        add(build(key, a, Type.CHOICE, label, help, warn, restart, false, pairs));
    }

    private static void toggle(String key, Area a, String label, String help, String warn, boolean restart) {
        add(build(key, a, Type.TOGGLE, label, help, warn, restart, false, "1", "Ligado", "0", "Desligado"));
    }

    static {
        // ---------------- Gráficos
        choice("DM_WINDOW_SIZE", Area.GRAPHICS, "Resolução do jogo",
               "Tamanho da janela do jogo; os alvos 3D escalam com ele.", "", true,
               "2560x1440", "1440p", "1920x1080", "1080p", "1280x720", "720p");
        add(build("DM_RENDER_SCALE", Area.GRAPHICS, Type.CHOICE, "Escala de render 3D (experimental)",
               "Fixa as vistas 3D numa fração do tamanho e desliga a resolução dinâmica.",
               "O nome desta chave foi deduzido; se o host não a reconhecer, ela não faz efeito.", false, true,
               "0.6133", "≈720p fixa", "0.46875", "≈540p fixa", "0.4167", "≈480p fixa", "0.3125", "≈360p fixa"));
        choice("DM_VK_NDSR", Area.GRAPHICS, "Upscaler",
               "O que roda no lugar da rede neural de upscale do jogo. A rede do jogo é a mais pesada.", "", false,
               "4", "SGSR 1 (nítido, leve)", "1", "Estiramento suave (mais barato)", "2", "FSR 1", "3", "Vizinho mais próximo",
               "0", "Rede do próprio jogo (pesada)");
        choice("DM_OOT_DRAW_DISTANCE", Area.GRAPHICS, "Distância de desenho",
               "Limita até onde a câmera enxerga, em unidades do jogo. O jogo deixa de desenhar o que passa disso.",
               "O cenário distante some e aparece conforme você anda.", false,
               "300", "Longa (300)", "150", "Média (150)", "80", "Curta (80)", "40", "Muito curta (40)");
        choice("DM_OOT_FOG_AT_CUT", Area.GRAPHICS, "Neblina no corte",
               "Esconde o corte da distância de desenho com neblina. Só vale com a distância de desenho definida.", "", false,
               "1", "Leve", "2", "Média", "3", "Forte");
        choice("DM_OOT_FOLIAGE_DISTANCE", Area.GRAPHICS, "Distância da folhagem",
               "Porcentagem da distância em que árvores baixas, folhas e vegetação rasteira são desenhadas.", "", false,
               "75", "Longa (75%)", "50", "Média (50%)", "35", "Curta (35%)", "25", "Mínima (25%)");
        choice("DM_OOT_LOD_SCALE", Area.GRAPHICS, "Distância dos níveis de detalhe",
               "Os modelos trocam para versões mais simples mais perto da câmera.", "", false,
               "0.75", "Um pouco mais perto", "0.5", "Mais perto", "0.3", "Muito mais perto");
        choice("DM_OOT_SHADOW_RANGE", Area.GRAPHICS, "Alcance das sombras",
               "Limita a última faixa da sombra dinâmica: o último dos três mapas de sombra cobre e desenha menos.", "", false,
               "500", "Longo (500)", "200", "Médio (200)", "100", "Curto (100)", "50", "Muito curto (50)");
        toggle("DM_VK_VEGETATION", Area.GRAPHICS, "Vegetação completa",
               "Desligado omite os desenhos de vegetação revisados pelo perfil do jogo: ganha desempenho, a vegetação some.",
               "Visual bem mais vazio.", false);
        toggle("DM_VK_STRETCH", Area.GRAPHICS, "Esticar para a tela",
               "Estica a imagem por toda a janela em vez de manter a proporção.", "", false);
        choice("DM_VK_PICTURE_ASPECT", Area.GRAPHICS, "Formato da imagem",
               "Ajusta a imagem e as câmeras 3D a esta proporção (largura:altura).", "", false,
               "13:6", "Tela cheia do S24 FE (13:6)", "20:9", "20:9", "21:9", "21:9", "4:3", "4:3");

        // ---------------- Desempenho
        choice("DM_FPS_TARGET", Area.PERFORMANCE, "Limite de quadros",
               "Fixa o alvo em 30 ou 60 quadros por segundo.", "Num celular de 8 GB, 30 costuma ser mais estável.", false,
               "30", "30 fps", "60", "60 fps");
        toggle("DM_OOT_FPS_UNLOCK", Area.PERFORMANCE, "Quadros liberados (lógica em tempo real)",
               "A lógica do jogo segue o tempo real: a velocidade se mantém quando os fps mudam. Não aumenta os fps.", "", true);
        choice("DM_VK_PSO_ASYNC", Area.PERFORMANCE, "Pipelines em segundo plano (threads)",
               "Threads que montam os pipelines gráficos que faltam (no máximo 4). O launcher usa 2 por padrão.", "", true,
               "0", "Nenhuma", "1", "1", "2", "2", "3", "3", "4", "4");
        choice("DM_VK_PSO_SLOTS", Area.PERFORMANCE, "Compilações simultâneas",
               "Quantas compilações de pipeline rodam ao mesmo tempo. Menos economiza memória e CPU.", "", false,
               "1", "1", "2", "2", "4", "4");
        toggle("DM_VK_INSTANCE", Area.PERFORMANCE, "Desenhos instanciados",
               "Junta repetições do mesmo modelo num só desenho. Menos CPU; pode causar falhas visuais.", "Experimental.", false);
        toggle("DM_VK_MESH", Area.PERFORMANCE, "Mesh shaders do driver",
               "Desligado emula os estágios de task e mesh por compute. Ligado usa a extensão do driver, se houver.", "", true);

        // ---------------- Memória
        toggle("DM_MEM_FILEBACK", Area.MEMORY, "Memória apoiada em arquivo",
               "Base do RAM saver: páginas limpas vão para um arquivo temporário em vez de ficarem na RAM.", "Grava no armazenamento.", false);
        choice("DM_MEM_FILEBACK_KINDS", Area.MEMORY, "O que vai para o armazenamento",
               "Quais pools de memória viram arquivo. Com texturas, cada área carregada grava no armazenamento.",
               "Texturas: mais gravações no armazenamento (desgaste).", false,
               "shader", "Só shaders", "shader,texture", "Shaders e texturas");
        choice("DM_VK_RAM_SAVER", Area.MEMORY, "RAM saver",
               "Normal limita o cache de texturas a 1/4 da RAM. Forte também descarta 2 níveis das texturas, limita o cache a 1/6 da RAM e usa 1 compilação por vez.",
               "", false, "1", "Normal", "2", "Forte");
        toggle("DM_VK_TEX_SOFT", Area.MEMORY, "Texturas suaves",
               "Texturas grandes ficam sem o nível mais fino: menos memória, textura um pouco mais macia.", "", false);
        choice("DM_VK_TEX_SOFT_LEVELS", Area.MEMORY, "Níveis das texturas suaves",
               "Quantos dos níveis mais finos ficam de fora (1 a 3).", "Quanto mais níveis, mais macia a textura.", false,
               "1", "1 nível", "2", "2 níveis", "3", "3 níveis");
        choice("DM_VK_IMG_LIMIT_MB", Area.MEMORY, "Limite do cache de texturas (MiB)",
               "Substitui o limite medido automaticamente.", "Um limite alto demais deixa o Android matar o jogo.", false,
               "768", "768", "1024", "1024", "1536", "1536", "2048", "2048", "3072", "3072", "4096", "4096");
        toggle("DM_VK_IMG_PSI", Area.MEMORY, "Guarda contra pressão de memória",
               "O cache de texturas diminui sozinho quando o sistema está com pouca memória.", "", false);
        toggle("DM_OOT_TEXTURE_POOL_X2", Area.MEMORY, "Pool de texturas em dobro",
               "Dobra a memória gráfica inicial do jogo.", "Gasta muita memória: evite em 8 GB.", true);
        toggle("DM_OOT_MAX_RESOLUTION", Area.MEMORY, "Resolução 3D máxima",
               "Força a resolução 3D completa do modo e liga o pool de texturas em dobro.", "Gasta muita memória: evite em 8 GB.", true);

        // ---------------- Jogo
        choice("DM_AUDIO_VOLUME", Area.GAME, "Volume do áudio",
               "Ganho de saída do host, de 0 a 100.", "", false,
               "100", "100%", "75", "75%", "50", "50%", "25", "25%", "0", "Mudo");

        // ---------------- Perfis
        PROFILES.add(profile("performance", "Performance",
            "Pensado para 8 GB: resolução baixa, sem vegetação, cenário curto, RAM saver forte, 30 fps. Visual bem mais feio.",
            "DM_WINDOW_SIZE=1280x720", "DM_RENDER_SCALE=0.46875", "DM_VK_NDSR=1", "DM_FPS_TARGET=30",
            "DM_OOT_DRAW_DISTANCE=80", "DM_OOT_FOG_AT_CUT=2", "DM_OOT_FOLIAGE_DISTANCE=35", "DM_OOT_LOD_SCALE=0.5",
            "DM_OOT_SHADOW_RANGE=100", "DM_VK_VEGETATION=0",
            "DM_MEM_FILEBACK=1", "DM_MEM_FILEBACK_KINDS=shader,texture", "DM_VK_RAM_SAVER=2", "DM_VK_TEX_SOFT=1",
            "DM_VK_TEX_SOFT_LEVELS=2", "DM_VK_IMG_LIMIT_MB=1024", "DM_VK_PSO_ASYNC=2", "DM_VK_PSO_SLOTS=1"));
        PROFILES.add(profile("economy", "Economia extrema de RAM",
            "Último recurso se o Android ainda fecha o jogo: 360p, tudo curto, texturas bem macias. O visual fica muito pobre.",
            "DM_WINDOW_SIZE=1280x720", "DM_RENDER_SCALE=0.3125", "DM_VK_NDSR=1", "DM_FPS_TARGET=30",
            "DM_OOT_DRAW_DISTANCE=40", "DM_OOT_FOG_AT_CUT=3", "DM_OOT_FOLIAGE_DISTANCE=25", "DM_OOT_LOD_SCALE=0.3",
            "DM_OOT_SHADOW_RANGE=50", "DM_VK_VEGETATION=0",
            "DM_MEM_FILEBACK=1", "DM_MEM_FILEBACK_KINDS=shader,texture", "DM_VK_RAM_SAVER=2", "DM_VK_TEX_SOFT=1",
            "DM_VK_TEX_SOFT_LEVELS=3", "DM_VK_IMG_LIMIT_MB=768", "DM_VK_PSO_ASYNC=1", "DM_VK_PSO_SLOTS=1"));
        PROFILES.add(profile("balanced", "Equilibrado",
            "1080p, cenário médio, RAM saver normal. Tende a precisar de mais que 8 GB.",
            "DM_WINDOW_SIZE=1920x1080", "DM_VK_NDSR=4", "DM_FPS_TARGET=30",
            "DM_OOT_DRAW_DISTANCE=150", "DM_OOT_FOG_AT_CUT=1", "DM_OOT_FOLIAGE_DISTANCE=50", "DM_OOT_LOD_SCALE=0.75",
            "DM_OOT_SHADOW_RANGE=200",
            "DM_MEM_FILEBACK=1", "DM_MEM_FILEBACK_KINDS=shader,texture", "DM_VK_RAM_SAVER=1", "DM_VK_TEX_SOFT=1",
            "DM_VK_TEX_SOFT_LEVELS=1", "DM_VK_IMG_LIMIT_MB=2048", "DM_VK_PSO_ASYNC=2", "DM_VK_PSO_SLOTS=2"));
        PROFILES.add(profile("quality", "Qualidade",
            "1080p com o padrão do jogo nas distâncias. Pensado para celulares de 12 GB ou mais; em 8 GB o Android deve fechar o jogo.",
            "DM_WINDOW_SIZE=1920x1080", "DM_VK_NDSR=4", "DM_VK_PSO_ASYNC=2"));
        PROFILES.add(profile("default", "Padrão do host", "Não grava nenhuma chave: vale o que o Banana Native decidir."));
    }

    private static Profile profile(String id, String name, String summary, String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (String s : kv) {
            int eq = s.indexOf('=');
            m.put(s.substring(0, eq), s.substring(eq + 1));
        }
        return new Profile(id, name, summary, m);
    }

    public static List<Option> options() { return Collections.unmodifiableList(OPTIONS); }
    public static List<Profile> profiles() { return Collections.unmodifiableList(PROFILES); }
    public static Option find(String key) { return BY_KEY.get(key); }

    public static Profile profile(String id) {
        for (Profile p : PROFILES) if (p.id.equals(id)) return p;
        return null;
    }
}
