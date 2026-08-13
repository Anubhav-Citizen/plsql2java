package com.plsql2java.translation.rules;

import com.plsql2java.translation.engine.TranslationRule;
import com.plsql2java.translation.model.AstNode;
import com.plsql2java.translation.model.ConstructType;
import com.plsql2java.translation.model.TranslationContext;
import com.plsql2java.translation.model.TranslationOutcome;
import org.springframework.stereotype.Component;

/**
 * Translates an Oracle TRIGGER to JPA entity lifecycle callback methods.
 *
 * BEFORE INSERT trigger  →  @PrePersist method on the owning @Entity
 * BEFORE UPDATE trigger  →  @PreUpdate  method on the owning @Entity
 * AFTER  INSERT/UPDATE   →  @PostPersist / @PostUpdate
 *
 * Sequence-based ID assignment (:NEW.ID := SEQ.NEXTVAL) is replaced by
 * @GeneratedValue(strategy = SEQUENCE) — handled by SequenceDefRule.
 */
@Component
public class TriggerDefRule implements TranslationRule {

    @Override
    public ConstructType getConstructType() {
        return ConstructType.TRIGGER_DEF;
    }

    @Override
    public TranslationOutcome apply(AstNode node, TranslationContext context) {
        String name   = node.getAttribute("name");
        String source = node.getAttribute("source");

        TriggerTiming timing = detectTiming(source);
        TriggerEvent  event  = detectEvent(source);
        String        table  = detectTable(source);
        String        entity = toPascalCase(table != null ? table : "Entity");

        String jpaAnnotation = resolveAnnotation(timing, event);
        String methodName    = resolveMethodName(timing, event);

        String snippet = String.join("\n",
            "// TRIGGER: " + name,
            "// Timing : " + timing + "  Event: " + event + "  Table: " + (table != null ? table : "UNKNOWN"),
            "//",
            "// Add the following lifecycle callback to the " + entity + " @Entity class:",
            "//",
            "// " + jpaAnnotation,
            "// public void " + methodName + "() {",
            detectIdAssignment(source)
                ? "//     // ID assignment handled by @SequenceGenerator — remove manual assignment"
                : "//     // TODO: implement trigger logic",
            detectTimestampAssignment(source)
                ? "//     this.updatedAt = java.time.LocalDateTime.now();"
                : "//     // TODO: implement trigger logic",
            "// }"
        );

        return TranslationOutcome.translated(snippet);
    }

    // ── Detection helpers ─────────────────────────────────────────────────────

    private enum TriggerTiming { BEFORE, AFTER, INSTEAD_OF, UNKNOWN }
    private enum TriggerEvent  { INSERT, UPDATE, DELETE, INSERT_OR_UPDATE, UNKNOWN }

    private TriggerTiming detectTiming(String source) {
        if (source == null) return TriggerTiming.UNKNOWN;
        String up = source.toUpperCase();
        if (up.contains("BEFORE"))     return TriggerTiming.BEFORE;
        if (up.contains("AFTER"))      return TriggerTiming.AFTER;
        if (up.contains("INSTEAD OF")) return TriggerTiming.INSTEAD_OF;
        return TriggerTiming.UNKNOWN;
    }

    private TriggerEvent detectEvent(String source) {
        if (source == null) return TriggerEvent.UNKNOWN;
        String up = source.toUpperCase();
        boolean ins = up.contains("INSERT");
        boolean upd = up.contains("UPDATE");
        boolean del = up.contains("DELETE");
        if (ins && upd) return TriggerEvent.INSERT_OR_UPDATE;
        if (ins)        return TriggerEvent.INSERT;
        if (upd)        return TriggerEvent.UPDATE;
        if (del)        return TriggerEvent.DELETE;
        return TriggerEvent.UNKNOWN;
    }

    private String detectTable(String source) {
        if (source == null) return null;
        // Match: ON <TABLE_NAME>
        java.util.regex.Matcher m = java.util.regex.Pattern
            .compile("\\bON\\s+([A-Za-z_][A-Za-z0-9_]*)\\b", java.util.regex.Pattern.CASE_INSENSITIVE)
            .matcher(source);
        return m.find() ? m.group(1) : null;
    }

    private boolean detectIdAssignment(String source) {
        return source != null && source.toUpperCase().contains("NEXTVAL");
    }

    private boolean detectTimestampAssignment(String source) {
        if (source == null) return false;
        String up = source.toUpperCase();
        return up.contains("SYSDATE") || up.contains("SYSTIMESTAMP")
            || up.contains("UPDATED_AT") || up.contains("UPDATED_DATE");
    }

    private String resolveAnnotation(TriggerTiming timing, TriggerEvent event) {
        if (timing == TriggerTiming.BEFORE && event == TriggerEvent.INSERT)           return "@PrePersist";
        if (timing == TriggerTiming.BEFORE && event == TriggerEvent.UPDATE)           return "@PreUpdate";
        if (timing == TriggerTiming.BEFORE && event == TriggerEvent.INSERT_OR_UPDATE) return "@PrePersist // also add @PreUpdate";
        if (timing == TriggerTiming.AFTER  && event == TriggerEvent.INSERT)           return "@PostPersist";
        if (timing == TriggerTiming.AFTER  && event == TriggerEvent.UPDATE)           return "@PostUpdate";
        return "// @PrePersist or @PreUpdate — determine from trigger logic";
    }

    private String resolveMethodName(TriggerTiming timing, TriggerEvent event) {
        String t = timing.name().toLowerCase();
        String e = event.name().toLowerCase().replace("_or_", "Or");
        return t + Character.toUpperCase(e.charAt(0)) + e.substring(1);
    }

    private static String toPascalCase(String name) {
        if (name == null || name.isBlank()) return "Unknown";
        StringBuilder sb = new StringBuilder();
        boolean cap = true;
        for (char c : name.toCharArray()) {
            if (c == '_') { cap = true; }
            else if (cap) { sb.append(Character.toUpperCase(c)); cap = false; }
            else { sb.append(Character.toLowerCase(c)); }
        }
        return sb.toString();
    }
}
