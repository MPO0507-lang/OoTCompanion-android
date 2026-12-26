package app.ootcompanion.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Confere um pacote de driver de GPU (.zip com meta.json + biblioteca .so) ANTES de usar.
 * Regras iguais as que o Banana Native aplica (ate 256 arquivos, ate 512 MB descompactado,
 * meta.json obrigatorio) mais: biblioteca ARM64, minApi, caminhos suspeitos e hash SHA-256.
 */
public final class DriverCheck {
    private DriverCheck() {}

    public static final class Limits {
        public int maxFiles = 256;
        public long maxUnpackedBytes = 512L << 20;
        public long maxZipBytes = 512L << 20;
    }

    public static final class Result {
        public boolean ok;
        public final List<String> errors = new ArrayList<>();
        public final List<String> warnings = new ArrayList<>();
        public String name = "", author = "", packageVersion = "", driverVersion = "", libraryName = "";
        public long minApi = 0, zipBytes = 0, unpackedBytes = 0;
        public int files = 0;
        public String sha256 = null;
    }

    private static final class Counting extends java.io.FilterInputStream {
        long count;
        Counting(InputStream in) { super(in); }
        @Override public int read() throws IOException { int b = super.read(); if (b >= 0) count++; return b; }
        @Override public int read(byte[] b, int o, int l) throws IOException { int n = super.read(b, o, l); if (n > 0) count += n; return n; }
    }

    static boolean suspicious(String n) {
        if (n.startsWith("/") || n.startsWith("\\") || n.indexOf(':') >= 0 || n.indexOf('\0') >= 0) return true;
        for (String part : n.split("[/\\\\]")) if (part.equals("..")) return true;
        return false;
    }

    private static String hex(byte[] d) {
        StringBuilder sb = new StringBuilder();
        for (byte b : d) sb.append(String.format("%02x", b & 255));
        return sb.toString();
    }

    private static String base(String n) {
        int s = Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\'));
        return s >= 0 ? n.substring(s + 1) : n;
    }

    public static Result inspect(InputStream in, int deviceSdk, Limits lim) throws IOException {
        final Result r = new Result();
        MessageDigest md;
        try { md = MessageDigest.getInstance("SHA-256"); } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        Counting counting = new Counting(in);
        DigestInputStream dis = new DigestInputStream(counting, md);
        ZipInputStream zis = new ZipInputStream(dis);

        String metaText = null;
        Map<String, byte[]> heads = new HashMap<>();
        byte[] buf = new byte[64 * 1024];
        boolean aborted = false;
        ZipEntry e;
        try {
            while ((e = zis.getNextEntry()) != null) {
                String name = e.getName();
                if (suspicious(name)) { r.errors.add("caminho suspeito dentro do zip: " + name); aborted = true; break; }
                if (e.isDirectory()) continue;
                if (++r.files > lim.maxFiles) { r.errors.add("mais de " + lim.maxFiles + " arquivos: não é um pacote de driver"); aborted = true; break; }

                boolean isMeta = name.equals("meta.json") || name.endsWith("/meta.json");
                int keep = isMeta ? 64 * 1024 : 32;
                ByteArrayOutputStream head = new ByteArrayOutputStream();
                int n;
                while ((n = zis.read(buf)) > 0) {
                    r.unpackedBytes += n;
                    if (r.unpackedBytes > lim.maxUnpackedBytes) {
                        r.errors.add("mais de " + (lim.maxUnpackedBytes >> 20) + " MB descompactado: não é um pacote de driver");
                        aborted = true;
                        break;
                    }
                    if (head.size() < keep) head.write(buf, 0, Math.min(n, keep - head.size()));
                }
                if (aborted) break;
                if (isMeta && metaText == null) metaText = new String(head.toByteArray(), "UTF-8");
                else heads.put(name, head.toByteArray());
            }
        } catch (java.util.zip.ZipException ze) {
            r.errors.add("o arquivo não é um zip válido: " + ze.getMessage());
            aborted = true;
        } catch (java.io.EOFException eof) {
            r.errors.add("o zip está incompleto (truncado)");
            aborted = true;
        } catch (RuntimeException re) {
            // nomes invalidos, cabecalhos corrompidos etc.: o zip esta danificado
            r.errors.add("o zip está corrompido (" + re.getClass().getSimpleName() + ")");
            aborted = true;
        }
        if (!aborted) {
            byte[] drain = new byte[64 * 1024];
            while (dis.read(drain) >= 0) { /* completa o hash e a contagem */ }
            r.sha256 = hex(md.digest());
        }
        r.zipBytes = counting.count;
        if (r.zipBytes > lim.maxZipBytes) r.errors.add("zip maior que " + (lim.maxZipBytes >> 20) + " MB");

        if (r.files == 0 && r.errors.isEmpty()) r.errors.add("o zip está vazio ou não é um zip");
        if (metaText == null) {
            if (r.errors.isEmpty() || !aborted) r.errors.add("não há meta.json no zip: não é um pacote de driver");
        } else {
            readMeta(r, metaText, heads, deviceSdk);
        }
        if (r.unpackedBytes > 0 && r.zipBytes > 0 && r.unpackedBytes / Math.max(1, r.zipBytes) > 200)
            r.warnings.add("taxa de compressão muito alta; confira a origem do arquivo");
        r.ok = r.errors.isEmpty();
        return r;
    }

    private static void readMeta(Result r, String text, Map<String, byte[]> heads, int deviceSdk) {
        Map<String, Object> m;
        try { m = MiniJson.parseObject(text); }
        catch (IllegalArgumentException ex) { r.errors.add("meta.json inválido: " + ex.getMessage()); return; }

        r.name = str(m, "name");
        r.author = str(m, "author");
        r.packageVersion = str(m, "packageVersion");
        r.driverVersion = str(m, "driverVersion");
        r.libraryName = str(m, "libraryName");
        Object ma = m.get("minApi");
        r.minApi = ma instanceof Number ? ((Number) ma).longValue() : 0;

        if (r.libraryName.isEmpty()) { r.errors.add("meta.json não diz qual é a biblioteca (libraryName)"); return; }
        if (r.libraryName.indexOf('/') >= 0 || r.libraryName.indexOf('\\') >= 0 || r.libraryName.contains(".."))
            { r.errors.add("libraryName inválido: " + r.libraryName); return; }
        if (r.name.isEmpty()) r.warnings.add("meta.json sem nome");
        if (r.minApi > deviceSdk) r.errors.add("o driver exige Android API " + r.minApi + " e este aparelho tem API " + deviceSdk);

        byte[] lib = null;
        for (Map.Entry<String, byte[]> en : heads.entrySet())
            if (en.getKey().equals(r.libraryName) || base(en.getKey()).equals(r.libraryName)) { lib = en.getValue(); break; }
        if (lib == null) { r.errors.add("a biblioteca " + r.libraryName + " não está dentro do zip"); return; }
        if (lib.length < 20 || lib[0] != 0x7F || lib[1] != 'E' || lib[2] != 'L' || lib[3] != 'F') {
            r.errors.add("a biblioteca não é um arquivo ELF");
        } else {
            boolean is64 = lib[4] == 2, little = lib[5] == 1;
            int machine = (lib[18] & 255) | ((lib[19] & 255) << 8);
            if (!is64 || !little || machine != 0xB7) r.errors.add("a biblioteca não é ARM64 (AArch64); este aparelho precisa de ARM64");
        }
        Matcher v = Pattern.compile("Vulkan\\s+(\\d+)\\.(\\d+)").matcher(r.driverVersion);
        if (v.find()) {
            int major = Integer.parseInt(v.group(1)), minor = Integer.parseInt(v.group(2));
            if (major < 1 || (major == 1 && minor < 3)) r.warnings.add("o driver diz Vulkan " + major + "." + minor + "; o host exige Vulkan 1.3");
        } else {
            r.warnings.add("a versão do Vulkan não consta em driverVersion; confirme que o driver é Vulkan 1.3 ou mais novo");
        }
    }

    private static String str(Map<String, Object> m, String k) {
        Object o = m.get(k);
        return o == null ? "" : String.valueOf(o);
    }
}
