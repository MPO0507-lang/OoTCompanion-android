import app.ootcompanion.core.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Testes do nucleo (sem Android). Uso: java -cp out CoreTests [iteracoes_de_fuzz] */
public class CoreTests {
    static int checks = 0;

    static void check(boolean c, String what) {
        checks++;
        if (!c) { System.err.println("FALHOU: " + what); System.exit(1); }
    }

    // ------------------------------------------------------------- MiniJson
    static void testJson(int iters) {
        Map<String, Object> m = MiniJson.parseObject("{\"a\": 1, \"b\": \"x\\ny\\u00e9\\\"\", \"c\": [1, 2, {\"d\": null}], \"e\": true, \"f\": -2.5e1 }");
        check(((Number) m.get("a")).longValue() == 1, "json inteiro");
        check("x\nyé\"".equals(m.get("b")), "json escapes");
        check(m.get("e") == Boolean.TRUE && ((Number) m.get("f")).doubleValue() == -25.0, "json bool e decimal");
        check(MiniJson.parseObject("{}").isEmpty(), "json vazio");
        String[] bad = { "", "{", "{\"a\":}", "{\"a\":1,}", "{\"a\" 1}", "[1]", "{\"a\":1} x", "{\"a\":\"\\q\"}", "{\"a\":\"\\u12\"}", "{\"a\":\"abc", "{\"a\":\"\u0001\"}", "{a:1}" };
        for (String b : bad) {
            try { MiniJson.parseObject(b); check(false, "json invalido aceito: " + b); } catch (IllegalArgumentException ok) { checks++; }
        }
        StringBuilder deep = new StringBuilder();
        for (int i = 0; i < 100; i++) deep.append("{\"a\":");
        deep.append("1");
        for (int i = 0; i < 100; i++) deep.append("}");
        try { MiniJson.parseObject(deep.toString()); check(false, "json fundo demais aceito"); } catch (IllegalArgumentException ok) { checks++; }

        // fuzz: so IllegalArgumentException e permitido
        Random rnd = new Random(1);
        String seed = "{\"schemaVersion\":1,\"name\":\"RADV\",\"minApi\":34,\"libraryName\":\"vulkan.radeon.so\",\"x\":[1,2,{\"y\":\"z\"}]}";
        for (int i = 0; i < iters; i++) {
            char[] c = seed.toCharArray();
            int muts = 1 + rnd.nextInt(4);
            String pool = "{}[],:\"\\ 0aeE.-+";
            for (int k = 0; k < muts; k++) c[rnd.nextInt(c.length)] = (char) (rnd.nextInt(3) == 0 ? rnd.nextInt(128) : pool.charAt(rnd.nextInt(pool.length())));
            String s = new String(c);
            if (rnd.nextBoolean() && s.length() > 3) s = s.substring(0, rnd.nextInt(s.length()));
            try { MiniJson.parseObject(s); } catch (IllegalArgumentException ok) { /* esperado */ }
        }
    }

    // ------------------------------------------------------------- Catalogo e arquivo env
    static void testCatalog() {
        Set<String> keys = new HashSet<>();
        for (Catalog.Option o : Catalog.options()) {
            check(keys.add(o.key), "chave repetida " + o.key);
            check(o.key.startsWith("DM_"), "chave fora do padrao " + o.key);
            check(o.values.length == o.labels.length && o.values[0].isEmpty(), "valores/rotulos " + o.key);
            check(!o.label.isEmpty() && !o.help.isEmpty(), "texto vazio " + o.key);
            check(o.accepts("") && !o.accepts("valor-que-nao-existe") && !o.accepts(null), "accepts " + o.key);
            Set<String> vs = new HashSet<>(Arrays.asList(o.values));
            check(vs.size() == o.values.length, "valor repetido em " + o.key);
        }
        check(Catalog.profiles().size() == 5, "5 perfis");
        for (Catalog.Profile p : Catalog.profiles()) {
            for (Map.Entry<String, String> e : p.values.entrySet()) {
                Catalog.Option o = Catalog.find(e.getKey());
                check(o != null, "perfil " + p.id + " usa chave fora do catalogo " + e.getKey());
                check(o.accepts(e.getValue()), "perfil " + p.id + " valor invalido em " + e.getKey() + "=" + e.getValue());
            }
        }
        check(Catalog.profile("default").values.isEmpty(), "perfil padrao nao grava nada");
        Catalog.Profile perf = Catalog.profile("performance");
        check("1280x720".equals(perf.values.get("DM_WINDOW_SIZE")) && "30".equals(perf.values.get("DM_FPS_TARGET")), "performance: resolucao e fps");
        check("0".equals(perf.values.get("DM_VK_VEGETATION")) && "2".equals(perf.values.get("DM_VK_RAM_SAVER")), "performance: vegetacao e RAM saver");
        check(!perf.values.containsKey("DM_OOT_TEXTURE_POOL_X2") && !perf.values.containsKey("DM_OOT_MAX_RESOLUTION"), "performance nao liga o que gasta memoria");
        check(Catalog.find("DM_NAO_EXISTE") == null && Catalog.profile("xx") == null, "busca inexistente");
        // cada perfil de 8 GB nao pode gerar aviso
        for (String id : new String[] { "performance", "economy", "balanced", "default" })
            check(EnvFile.validate(Catalog.profile(id).values, 7600).isEmpty(), "perfil " + id + " gera aviso em 8 GB: " + EnvFile.validate(Catalog.profile(id).values, 7600));
        // o perfil Performance e mais leve que o Equilibrado em tudo que importa
        Catalog.Profile bal = Catalog.profile("balanced"), eco = Catalog.profile("economy");
        check(Integer.parseInt(perf.values.get("DM_OOT_DRAW_DISTANCE")) < Integer.parseInt(bal.values.get("DM_OOT_DRAW_DISTANCE")), "performance: distancia menor");
        check(Integer.parseInt(eco.values.get("DM_OOT_DRAW_DISTANCE")) < Integer.parseInt(perf.values.get("DM_OOT_DRAW_DISTANCE")), "economia: distancia ainda menor");
        check(Double.parseDouble(eco.values.get("DM_RENDER_SCALE")) < Double.parseDouble(perf.values.get("DM_RENDER_SCALE")), "economia: escala menor");
        check(Integer.parseInt(eco.values.get("DM_VK_IMG_LIMIT_MB")) < Integer.parseInt(perf.values.get("DM_VK_IMG_LIMIT_MB")), "economia: cache menor");
    }

    static void testEnvFile(int iters) {
        for (Catalog.Profile p : Catalog.profiles()) {
            String text = EnvFile.toText(p.values, p.name);
            EnvFile.Parsed back = EnvFile.parse(text);
            check(back.values.equals(p.values) && back.unknownKeys.isEmpty() && back.badLines.isEmpty(), "ida e volta do perfil " + p.id);
            check(p.id.equals(EnvFile.matchProfile(back.values)), "matchProfile " + p.id);
        }
        EnvFile.Parsed x = EnvFile.parse("# c\n\nDM_VK_NDSR=4\nDM_NOVA=1\nDM_FPS_TARGET=45\nsem igual\nDM_VK_VEGETATION=0  \r\n");
        check(x.values.size() == 2 && "4".equals(x.values.get("DM_VK_NDSR")) && "0".equals(x.values.get("DM_VK_VEGETATION")), "parse valores");
        check(x.unknownKeys.equals(Collections.singletonList("DM_NOVA")), "chave desconhecida");
        check(x.badLines.size() == 2, "linhas ruins (valor fora da lista e sem igual)");
        check(EnvFile.parse(null).values.isEmpty() && EnvFile.parse("").values.isEmpty(), "parse nulo e vazio");
        check(EnvFile.matchProfile(new HashMap<>()) != null && "default".equals(EnvFile.matchProfile(new HashMap<>())), "vazio = padrao");
        Map<String, String> custom = new LinkedHashMap<>(Catalog.profile("performance").values);
        custom.put("DM_VK_NDSR", "4");
        check(EnvFile.matchProfile(custom) == null, "personalizado nao casa com perfil");

        // regras cruzadas
        Map<String, String> v = new LinkedHashMap<>();
        v.put("DM_OOT_FOG_AT_CUT", "2");
        check(EnvFile.validate(v, 0).size() == 1, "neblina sem distancia");
        v.put("DM_OOT_DRAW_DISTANCE", "80");
        check(EnvFile.validate(v, 0).isEmpty(), "neblina com distancia");
        v.clear(); v.put("DM_VK_RAM_SAVER", "2"); v.put("DM_MEM_FILEBACK", "0");
        check(EnvFile.validate(v, 0).size() == 1, "RAM saver sem file-back");
        v.clear(); v.put("DM_VK_TEX_SOFT_LEVELS", "2"); v.put("DM_VK_TEX_SOFT", "0");
        check(EnvFile.validate(v, 0).size() == 1, "niveis com texturas suaves desligadas");
        v.clear(); v.put("DM_OOT_TEXTURE_POOL_X2", "1"); v.put("DM_OOT_MAX_RESOLUTION", "1"); v.put("DM_WINDOW_SIZE", "2560x1440"); v.put("DM_VK_IMG_LIMIT_MB", "4096");
        check(EnvFile.validate(v, 7600).size() == 4, "4 avisos em 8 GB");
        check(EnvFile.validate(v, 12000).isEmpty(), "sem avisos em 12 GB");
        check(EnvFile.validate(v, 0).isEmpty(), "RAM desconhecida: sem avisos de RAM");
        v.clear(); v.put("DM_LIXO", "1"); v.put("DM_VK_NDSR", "9");
        check(EnvFile.validate(v, 0).size() == 2, "chave desconhecida e valor invalido");

        // fuzz do parse: nunca lanca excecao
        Random rnd = new Random(7);
        String base = EnvFile.toText(Catalog.profile("performance").values, "x");
        for (int i = 0; i < iters; i++) {
            char[] c = base.toCharArray();
            for (int k = 0; k < 1 + rnd.nextInt(5); k++) c[rnd.nextInt(c.length)] = (char) rnd.nextInt(256);
            EnvFile.Parsed p = EnvFile.parse(new String(c));
            EnvFile.validate(p.values, 7600);
        }
    }

    // ------------------------------------------------------------- Prontidao
    static Readiness.Input phone(String model, long total, long avail, int sdk, long vk, long free) {
        Readiness.Input i = new Readiness.Input();
        i.model = model; i.hardware = "s5e9945"; i.totalRamMb = total; i.availRamMb = avail; i.sdk = sdk; i.vulkanVersion = vk; i.freeStorageMb = free;
        return i;
    }

    static void testReadiness() {
        long vk13 = (1L << 22) | (3L << 12), vk11 = (1L << 22) | (1L << 12);
        Readiness.Report s24 = Readiness.evaluate(phone("SM-S721B", 7600, 3000, 34, vk13, 100 * 1024));
        check(s24.isS24Fe && s24.verdict == Readiness.Verdict.MAYBE && "performance".equals(s24.recommendedProfile), "S24 FE: possivel, perfil Performance");
        check(Readiness.evaluate(phone("SM-S721U", 7600, 5000, 34, vk13, 100 * 1024)).isS24Fe, "S24 FE (variante)");
        check(!Readiness.evaluate(phone("SM-S931B", 12000, 6000, 35, vk13, 200 * 1024)).isS24Fe, "outro modelo");

        Readiness.Report big = Readiness.evaluate(phone("XX", 15500, 8000, 35, vk13, 200 * 1024));
        big.rows.removeIf(r -> r.name.equals("GPU"));
        check("balanced".equals(big.recommendedProfile), "12+ GB: Equilibrado");

        Readiness.Input clean = phone("XX", 15500, 8000, 35, vk13, 200 * 1024);
        clean.hardware = "qcom";
        check(Readiness.evaluate(clean).verdict == Readiness.Verdict.READY, "aparelho forte e sem avisos = pronto");

        check(Readiness.evaluate(phone("XX", 3800, 1000, 34, vk13, 100 * 1024)).verdict == Readiness.Verdict.BLOCKED, "4 GB bloqueia");
        check(Readiness.evaluate(phone("XX", 7600, 3000, 31, vk13, 100 * 1024)).verdict == Readiness.Verdict.BLOCKED, "Android 12 bloqueia");
        check(Readiness.evaluate(phone("XX", 0, 0, 34, vk13, 100 * 1024)).verdict == Readiness.Verdict.NEED_DATA, "RAM ilegivel = faltam medidas");
        check(Readiness.evaluate(phone("XX", Readiness.RAM_MIN_MB, 3000, 34, vk13, 1)).verdict == Readiness.Verdict.MAYBE, "no minimo ainda e ressalva");
        check(Readiness.evaluate(phone("XX", Readiness.RAM_MIN_MB - 1, 3000, 34, vk13, 1)).verdict == Readiness.Verdict.BLOCKED, "1 MB abaixo do minimo bloqueia");
        check("economy".equals(Readiness.evaluate(phone("XX", 7000, 3000, 34, vk13, 1)).recommendedProfile), "RAM minima recomenda economia");
        Readiness.Report old = Readiness.evaluate(phone("SM-S721B", 7600, 3000, 34, vk11, 100 * 1024));
        boolean warnVk = false;
        for (Readiness.Row r : old.rows) if (r.name.equals("Vulkan do sistema") && r.status == Readiness.Status.WARN) warnVk = true;
        check(warnVk, "Vulkan 1.1 do sistema gera ressalva");
        Random rnd = new Random(3);
        for (int i = 0; i < 20000; i++) {
            Readiness.Input in = phone(rnd.nextBoolean() ? "SM-S721B" : "ZZ", rnd.nextInt(20000) - 100, rnd.nextInt(10000) - 100, rnd.nextInt(40), rnd.nextInt(3) == 0 ? -1 : (1L << 22) | ((long) rnd.nextInt(5) << 12), rnd.nextInt(300000) - 10);
            Readiness.Report r = Readiness.evaluate(in);
            boolean reqFail = false;
            for (Readiness.Row row : r.rows) if (row.required && row.status == Readiness.Status.FAIL) reqFail = true;
            check((r.verdict == Readiness.Verdict.BLOCKED) == reqFail && !r.summary.isEmpty() && Catalog.profile(r.recommendedProfile) != null, "invariantes da prontidao");
        }
    }

    // ------------------------------------------------------------- Pacote de driver
    static byte[] elf(int machine, int cls) {
        byte[] b = new byte[64];
        b[0] = 0x7F; b[1] = 'E'; b[2] = 'L'; b[3] = 'F'; b[4] = (byte) cls; b[5] = 1; b[6] = 1;
        b[18] = (byte) (machine & 255); b[19] = (byte) (machine >> 8);
        return b;
    }

    static byte[] zip(Object... kv) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(bo)) {
            for (int i = 0; i < kv.length; i += 2) {
                z.putNextEntry(new ZipEntry((String) kv[i]));
                Object d = kv[i + 1];
                z.write(d instanceof String ? ((String) d).getBytes("UTF-8") : (byte[]) d);
                z.closeEntry();
            }
        }
        return bo.toByteArray();
    }

    static String meta(String lib, int minApi, String drv) {
        return "{\"schemaVersion\":1,\"name\":\"RADV Xclipse\",\"author\":\"alguem\",\"packageVersion\":\"1\",\"driverVersion\":\"" + drv
                + "\",\"minApi\":" + minApi + ",\"libraryName\":\"" + lib + "\"}";
    }

    static DriverCheck.Result run(byte[] z, int sdk, DriverCheck.Limits lim) throws Exception {
        return DriverCheck.inspect(new ByteArrayInputStream(z), sdk, lim);
    }

    static boolean hasError(DriverCheck.Result r, String part) {
        for (String e : r.errors) if (e.contains(part)) return true;
        return false;
    }

    static void testDriver() throws Exception {
        DriverCheck.Limits lim = new DriverCheck.Limits();
        byte[] good = zip("meta.json", meta("vulkan.radeon.so", 34, "Vulkan 1.4.368"), "vulkan.radeon.so", elf(0xB7, 2), "NOTICE.txt", "licencas");
        DriverCheck.Result r = run(good, 34, lim);
        check(r.ok && r.errors.isEmpty() && r.warnings.isEmpty(), "driver bom: " + r.errors + r.warnings);
        check("RADV Xclipse".equals(r.name) && "vulkan.radeon.so".equals(r.libraryName) && r.minApi == 34 && r.files == 3, "campos do meta");
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest(good)) sb.append(String.format("%02x", b & 255));
        check(sb.toString().equals(r.sha256) && r.zipBytes == good.length, "hash e tamanho do zip");

        check(hasError(run(zip("a.so", elf(0xB7, 2)), 34, lim), "meta.json"), "sem meta.json");
        check(hasError(run(zip("meta.json", meta("x.so", 34, "Vulkan 1.3"), "y.so", elf(0xB7, 2)), 34, lim), "não está dentro"), "biblioteca ausente");
        check(hasError(run(zip("meta.json", meta("x.so", 34, "Vulkan 1.3"), "x.so", elf(0x3E, 2)), 34, lim), "ARM64"), "x86-64 recusado");
        check(hasError(run(zip("meta.json", meta("x.so", 34, "Vulkan 1.3"), "x.so", elf(0xB7, 1)), 34, lim), "ARM64"), "32 bits recusado");
        check(hasError(run(zip("meta.json", meta("x.so", 34, "Vulkan 1.3"), "x.so", "texto"), 34, lim), "ELF"), "nao ELF");
        check(hasError(run(zip("meta.json", meta("x.so", 35, "Vulkan 1.3"), "x.so", elf(0xB7, 2)), 34, lim), "API 35"), "minApi acima do aparelho");
        check(hasError(run(zip("meta.json", "{ruim", "x.so", elf(0xB7, 2)), 34, lim), "meta.json inválido"), "json ruim");
        check(hasError(run(zip("meta.json", "{\"name\":\"x\"}", "x.so", elf(0xB7, 2)), 34, lim), "libraryName"), "sem libraryName");
        check(hasError(run(zip("meta.json", meta("../x.so", 34, "Vulkan 1.3"), "x.so", elf(0xB7, 2)), 34, lim), "libraryName inválido"), "libraryName com ..");
        check(hasError(run(zip("../fora.so", elf(0xB7, 2), "meta.json", meta("x.so", 34, "Vulkan 1.3")), 34, lim), "suspeito"), "zip-slip");
        check(hasError(run(zip("/abs/x.so", elf(0xB7, 2)), 34, lim), "suspeito"), "caminho absoluto");
        check(hasError(run("isto nao e um zip".getBytes(), 34, lim), "zip"), "nao e zip");
        check(!run(new byte[0], 34, lim).ok, "vazio");
        check(!run(zip(), 34, lim).ok, "zip sem arquivos");

        DriverCheck.Result w = run(zip("meta.json", meta("x.so", 34, "Vulkan 1.2.5"), "x.so", elf(0xB7, 2)), 34, lim);
        check(w.ok && w.warnings.size() == 1 && w.warnings.get(0).contains("1.3"), "Vulkan 1.2: so aviso");
        DriverCheck.Result nov = run(zip("meta.json", meta("x.so", 34, "sem versao"), "x.so", elf(0xB7, 2)), 34, lim);
        check(nov.ok && nov.warnings.size() == 1, "sem versao do Vulkan: aviso");
        DriverCheck.Result sub = run(zip("pasta/meta.json", meta("x.so", 34, "Vulkan 1.3"), "pasta/x.so", elf(0xB7, 2)), 34, lim);
        check(sub.ok, "tudo dentro de uma pasta");

        DriverCheck.Limits small = new DriverCheck.Limits();
        small.maxFiles = 3;
        check(hasError(run(zip("meta.json", meta("x.so", 34, "Vulkan 1.3"), "x.so", elf(0xB7, 2), "a", "1", "b", "2"), 34, small), "arquivos"), "arquivos demais");
        DriverCheck.Limits tiny = new DriverCheck.Limits();
        tiny.maxUnpackedBytes = 1000;
        check(hasError(run(zip("meta.json", meta("x.so", 34, "Vulkan 1.3"), "x.so", new byte[5000]), 34, tiny), "descompactado"), "descompactado demais");
        tiny = new DriverCheck.Limits();
        tiny.maxZipBytes = 100;
        check(hasError(run(good, 34, tiny), "zip maior"), "zip grande demais");
        // bomba de compressao: 20 MB de zeros ocupam poucos KB
        DriverCheck.Result bomb = run(zip("meta.json", meta("x.so", 34, "Vulkan 1.3"), "x.so", new byte[20 << 20]), 34, lim);
        boolean ratio = false;
        for (String s : bomb.warnings) if (s.contains("compressão")) ratio = true;
        check(ratio, "aviso de taxa de compressao");

        // fuzz do zip: nunca lanca excecao diferente de IOException
        Random rnd = new Random(11);
        for (int i = 0; i < 3000; i++) {
            byte[] z = good.clone();
            for (int k = 0; k < 1 + rnd.nextInt(6); k++) z[rnd.nextInt(z.length)] = (byte) rnd.nextInt(256);
            if (rnd.nextBoolean()) z = Arrays.copyOf(z, rnd.nextInt(z.length));
            try { run(z, 34, lim); } catch (java.io.IOException ok) { /* aceitavel */ }
        }

        // pacote real, se informado
        String real = System.getenv("DRIVER_ZIP");
        if (real != null && new File(real).exists()) {
            try (FileInputStream f = new FileInputStream(real)) {
                DriverCheck.Result rr = DriverCheck.inspect(f, 34, lim);
                System.out.println("  pacote real: ok=" + rr.ok + " nome=" + rr.name + " lib=" + rr.libraryName + " minApi=" + rr.minApi
                        + " arquivos=" + rr.files + " descompactado=" + (rr.unpackedBytes >> 20) + " MB hash=" + rr.sha256.substring(0, 16) + " avisos=" + rr.warnings + " erros=" + rr.errors);
                check(rr.ok && "vulkan.radeon.so".equals(rr.libraryName), "pacote real aceito");
            }
        }
    }

    public static void main(String[] args) throws Exception {
        int iters = args.length > 0 ? Integer.parseInt(args[0]) : 50000;
        System.out.println("json");          testJson(iters);
        System.out.println("catalogo");      testCatalog();
        System.out.println("env.txt");       testEnvFile(iters);
        System.out.println("prontidao");     testReadiness();
        System.out.println("driver");        testDriver();
        System.out.println("OK: " + checks + " verificacoes passaram");
    }
}
