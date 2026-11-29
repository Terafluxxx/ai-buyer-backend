package ru.aibuyer.mvp.imports;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Structurally valid records in input order, ready for row-level validation. */
record CsvFile(List<String> header, List<Row> rows) {
    enum Type {
        PRODUCTS(Set.of("sku", "name"), Set.of("category")),
        INVENTORY(Set.of("sku", "quantity"), Set.of()),
        SALES(Set.of("sku", "sale_date", "quantity"), Set.of()),
        SUPPLIERS(Set.of("supplier_name", "sku", "price", "delivery_days", "min_order"), Set.of());

        private final Set<String> required;
        private final Set<String> allowed;

        Type(Set<String> required, Set<String> optional) {
            this.required = required;
            var columns = new HashSet<>(required);
            columns.addAll(optional);
            allowed = Set.copyOf(columns);
        }

        void validateHeader(List<String> header) {
            var columns = new HashSet<>(header);
            if (columns.size() != header.size() || !columns.containsAll(required) || !allowed.containsAll(columns)) {
                throw new Invalid("INVALID_CSV");
            }
        }
    }

    record Row(int number, List<String> values) {}

    static final int MAX_BYTES = 10 * 1024 * 1024;
    static final int MAX_ROWS = 10_000;

    static final class Invalid extends IllegalArgumentException {
        Invalid(String code) { super(code); }
    }

    static CsvFile parse(Type type, byte[] bytes) {
        if (bytes.length > MAX_BYTES) throw new Invalid("FILE_TOO_LARGE");
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException ex) {
            throw new Invalid("INVALID_CSV");
        }
        var reader = new Reader(text);
        List<String> header = reader.next(type.allowed.size());
        type.validateHeader(header);
        var rows = new ArrayList<Row>();
        int number = 1;
        while (reader.hasNext()) {
            number++;
            var values = reader.next(header.size());
            if (values.isEmpty()) continue;
            if (values.size() != header.size()) throw new Invalid("INVALID_CSV");
            if (rows.size() >= MAX_ROWS) throw new Invalid("CSV_ROW_LIMIT");
            rows.add(new Row(number, values));
        }
        return new CsvFile(header, List.copyOf(rows));
    }

    private static final class Reader {
        private final String text;
        private int pos;

        Reader(String text) {
            this.text = text;
            pos = text.startsWith("\uFEFF") ? 1 : 0;
        }

        boolean hasNext() { return pos < text.length(); }

        private boolean newline() {
            return hasNext() && (text.charAt(pos) == '\r' || text.charAt(pos) == '\n');
        }

        private void endLine() {
            if (text.charAt(pos++) == '\r' && (!hasNext() || text.charAt(pos++) != '\n')) throw new Invalid("INVALID_CSV");
        }

        List<String> next(int maxColumns) {
            if (!hasNext()) return List.of();
            if (newline()) {
                endLine();
                return List.of();
            }
            var fields = new ArrayList<String>();
            while (true) {
                if (fields.size() == maxColumns) throw new Invalid("INVALID_CSV");
                fields.add(field());
                if (!hasNext()) break;
                if (newline()) {
                    endLine();
                    break;
                }
                if (text.charAt(pos++) != ',') throw new Invalid("INVALID_CSV");
            }
            return List.copyOf(fields);
        }

        private String field() {
            if (!hasNext() || text.charAt(pos) != '"') {
                int start = pos;
                while (hasNext() && !newline() && text.charAt(pos) != ',') {
                    if (text.charAt(pos++) == '"') throw new Invalid("INVALID_CSV");
                }
                return text.substring(start, pos);
            }
            pos++;
            var value = new StringBuilder();
            while (hasNext()) {
                char c = text.charAt(pos++);
                if (c == '"') {
                    if (!hasNext() || text.charAt(pos) != '"') return value.toString();
                    pos++;
                }
                value.append(c);
            }
            throw new Invalid("INVALID_CSV");
        }
    }
}
