package com.plsql2java.translation.rules;

import com.plsql2java.translation.engine.TranslationRule;
import com.plsql2java.translation.model.AstNode;
import com.plsql2java.translation.model.ConstructType;
import com.plsql2java.translation.model.TranslationContext;
import com.plsql2java.translation.model.TranslationOutcome;
import org.springframework.stereotype.Component;

/**
 * Translates an Oracle VIEW to a Spring Data JPA read-only repository query.
 *
 * Oracle VIEW  →  @Query(nativeQuery=true) method on a @Repository interface
 *                 + @Immutable @Entity mapped to the view name
 */
@Component
public class ViewDefRule implements TranslationRule {

    @Override
    public ConstructType getConstructType() {
        return ConstructType.VIEW_DEF;
    }

    @Override
    public TranslationOutcome apply(AstNode node, TranslationContext context) {
        String name   = node.getAttribute("name");
        String source = node.getAttribute("source");

        String entityName = toPascalCase(name != null ? name : "View");
        // Strip leading VW_ prefix if present
        if (entityName.toUpperCase().startsWith("Vw")) {
            entityName = entityName.substring(2);
        }

        String snippet = String.join("\n",
            "// VIEW: " + name + " -> @Immutable @Entity + @Query repository method",
            "//",
            "// 1. Entity class (read-only, mapped to view):",
            "// @Entity",
            "// @Immutable",
            "// @Table(name = \"" + (name != null ? name.toUpperCase() : "VIEW_NAME") + "\")",
            "// public class " + entityName + " { /* map columns from view */ }",
            "//",
            "// 2. Repository method:",
            "// @Query(value = \"" + sanitizeSql(source) + "\", nativeQuery = true)",
            "// List<" + entityName + "> findAll" + entityName + "();",
            "//",
            "// Original Oracle VIEW source preserved above for reference."
        );

        return TranslationOutcome.translated(snippet);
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

    private static String sanitizeSql(String source) {
        if (source == null || source.isBlank()) return "/* view SQL */";
        // Collapse whitespace and escape for Java string comment
        return source.replaceAll("\\s+", " ").trim().replace("\"", "'");
    }
}
