package app.ootcompanion.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Leitor de JSON minimo (sem dependencias), para o meta.json dos pacotes de driver. */
public final class MiniJson {
    private MiniJson() {}

    public static Map<String, Object> parseObject(String text) {
        P p = new P(text);
        p.ws();
        Map<String, Object> m = p.object(0);
        p.ws();
        if (!p.end()) throw new IllegalArgumentException("texto sobrando depois do objeto JSON");
        return m;
    }

    private static final class P {
        final String s;
        int i;
        P(String s) { this.s = s; }

        boolean end() { return i >= s.length(); }
        void ws() { while (i < s.length() && " \t\r\n".indexOf(s.charAt(i)) >= 0) i++; }

        char peek() {
            if (end()) throw new IllegalArgumentException("fim inesperado do JSON");
            return s.charAt(i);
        }

        void expect(char c) {
            if (peek() != c) throw new IllegalArgumentException("esperava '" + c + "' na posição " + i);
            i++;
        }

        Map<String, Object> object(int depth) {
            if (depth > 32) throw new IllegalArgumentException("JSON aninhado demais");
            Map<String, Object> m = new LinkedHashMap<>();
            expect('{');
            ws();
            if (peek() == '}') { i++; return m; }
            while (true) {
                ws();
                String k = string();
                ws();
                expect(':');
                ws();
                m.put(k, value(depth + 1));
                ws();
                char c = peek();
                i++;
                if (c == '}') return m;
                if (c != ',') throw new IllegalArgumentException("esperava ',' ou '}' na posição " + (i - 1));
            }
        }

        List<Object> array(int depth) {
            if (depth > 32) throw new IllegalArgumentException("JSON aninhado demais");
            List<Object> l = new ArrayList<>();
            expect('[');
            ws();
            if (peek() == ']') { i++; return l; }
            while (true) {
                ws();
                l.add(value(depth + 1));
                ws();
                char c = peek();
                i++;
                if (c == ']') return l;
                if (c != ',') throw new IllegalArgumentException("esperava ',' ou ']' na posição " + (i - 1));
            }
        }

        Object value(int depth) {
            char c = peek();
            if (c == '{') return object(depth);
            if (c == '[') return array(depth);
            if (c == '"') return string();
            if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
            if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
            if (s.startsWith("null", i)) { i += 4; return null; }
            return number();
        }

        Object number() {
            int st = i;
            if (!end() && (peek() == '-' || peek() == '+')) i++;
            while (!end() && "0123456789.eE+-".indexOf(peek()) >= 0) i++;
            String t = s.substring(st, i);
            if (t.isEmpty() || "-".equals(t) || "+".equals(t)) throw new IllegalArgumentException("valor inválido na posição " + st);
            try {
                if (t.indexOf('.') < 0 && t.indexOf('e') < 0 && t.indexOf('E') < 0) return Long.parseLong(t);
                return Double.parseDouble(t);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("número inválido: " + t);
            }
        }

        String string() {
            expect('"');
            StringBuilder b = new StringBuilder();
            while (true) {
                if (end()) throw new IllegalArgumentException("texto sem aspas finais");
                char c = s.charAt(i++);
                if (c == '"') return b.toString();
                if (c == '\\') {
                    if (end()) throw new IllegalArgumentException("escape incompleto");
                    char e = s.charAt(i++);
                    switch (e) {
                        case '"': b.append('"'); break;
                        case '\\': b.append('\\'); break;
                        case '/': b.append('/'); break;
                        case 'b': b.append('\b'); break;
                        case 'f': b.append('\f'); break;
                        case 'n': b.append('\n'); break;
                        case 'r': b.append('\r'); break;
                        case 't': b.append('\t'); break;
                        case 'u':
                            if (i + 4 > s.length()) throw new IllegalArgumentException("\\u incompleto");
                            try { b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); }
                            catch (NumberFormatException ex) { throw new IllegalArgumentException("\\u inválido"); }
                            i += 4;
                            break;
                        default: throw new IllegalArgumentException("escape inválido: \\" + e);
                    }
                } else if (c < 0x20) {
                    throw new IllegalArgumentException("caractere de controle dentro do texto");
                } else {
                    b.append(c);
                }
            }
        }
    }
}
