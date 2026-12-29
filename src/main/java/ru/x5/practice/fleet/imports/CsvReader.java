package ru.x5.practice.fleet.imports;

import java.util.ArrayList;
import java.util.List;

/** Разбирает по одной записи. Номер указывает на первую физическую строку записи. */
final class CsvReader {
    record Row(int number, List<String> cells, boolean malformed) {}

    private final String text;
    private int position;
    private int line = 1;

    CsvReader(String text) {
        this.text = text;
    }

    Row next() {
        if (position == text.length()) {
            return null;
        }
        int start = line;
        List<String> cells = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        boolean closed = false;
        boolean malformed = false;
        while (position < text.length()) {
            char current = text.charAt(position++);
            if (current == '\r' || current == '\n') {
                if (current == '\r' && peek('\n')) {
                    position++;
                }
                line++;
                if (!quoted) {
                    break;
                }
                cell.append('\n');
            } else if (quoted) {
                if (current != '"') {
                    cell.append(current);
                } else if (peek('"')) {
                    cell.append('"');
                    position++;
                } else {
                    quoted = false;
                    closed = true;
                }
            } else if (current == ',') {
                cells.add(cell.toString().strip());
                cell.setLength(0);
                closed = false;
            } else if (current == '"' && cell.isEmpty() && !closed) {
                quoted = true;
            } else {
                if (closed || current == '"') {
                    malformed = true;
                }
                cell.append(current);
            }
            if (current == 0) {
                malformed = true;
            }
        }
        cells.add(cell.toString().strip());
        return new Row(start, cells, quoted || malformed);
    }

    private boolean peek(char value) {
        return position < text.length() && text.charAt(position) == value;
    }
}
