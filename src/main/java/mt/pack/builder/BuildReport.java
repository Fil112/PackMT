package mt.pack.builder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Сборщик отчета о сборке: конфликты слияния, ошибки валидации и предупреждения.
 */
public class BuildReport {

    private final List<String> conflicts = Collections.synchronizedList(new ArrayList<>());
    private final List<String> warnings = Collections.synchronizedList(new ArrayList<>());
    private final List<String> errors = Collections.synchronizedList(new ArrayList<>());
    private final List<String> info = Collections.synchronizedList(new ArrayList<>());

    public void addConflict(String message) {
        conflicts.add(message);
    }

    public void addWarning(String message) {
        warnings.add(message);
    }

    public void addError(String message) {
        errors.add(message);
    }

    public void addInfo(String message) {
        info.add(message);
    }

    public int getConflictsCount() {
        return conflicts.size();
    }

    public int getWarningsCount() {
        return warnings.size();
    }

    public int getErrorsCount() {
        return errors.size();
    }

    public String toFormattedText(String title, long durationMs) {
        StringBuilder sb = new StringBuilder();
        sb.append("=== ").append(title).append(" ===\n");
        sb.append("Время сборки: ").append(durationMs).append(" мс\n");
        sb.append("Ошибок: ").append(errors.size())
                .append(" | Предупреждений: ").append(warnings.size())
                .append(" | Конфликтов: ").append(conflicts.size()).append('\n');

        appendSection(sb, "ИНФОРМАЦИЯ", info, 50);
        appendSection(sb, "ОШИБКИ", errors, 100);
        appendSection(sb, "ПРЕДУПРЕЖДЕНИЯ", warnings, 100);
        appendSection(sb, "КОНФЛИКТЫ ПЕРЕЗАПИСИ", conflicts, 100);

        return sb.toString();
    }

    private void appendSection(StringBuilder sb, String heading, List<String> items, int limit) {
        if (items.isEmpty()) {
            return;
        }
        sb.append("\n[").append(heading).append(" (").append(items.size()).append(")]\n");
        int count = Math.min(items.size(), limit);
        for (int i = 0; i < count; i++) {
            sb.append(" - ").append(items.get(i)).append('\n');
        }
        if (items.size() > limit) {
            sb.append(" ... и еще ").append(items.size() - limit).append(" записей.\n");
        }
    }
}
