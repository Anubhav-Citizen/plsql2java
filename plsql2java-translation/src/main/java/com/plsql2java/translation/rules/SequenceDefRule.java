package com.plsql2java.translation.rules;

import com.plsql2java.translation.engine.TranslationRule;
import com.plsql2java.translation.model.AstNode;
import com.plsql2java.translation.model.ConstructType;
import com.plsql2java.translation.model.TranslationContext;
import com.plsql2java.translation.model.TranslationOutcome;
import org.springframework.stereotype.Component;

/**
 * Translates an Oracle SEQUENCE to JPA @SequenceGenerator + @GeneratedValue annotations.
 *
 * Oracle SEQUENCE  →  @SequenceGenerator on the @Id field of the owning @Entity
 */
@Component
public class SequenceDefRule implements TranslationRule {

    @Override
    public ConstructType getConstructType() {
        return ConstructType.SEQUENCE_DEF;
    }

    @Override
    public TranslationOutcome apply(AstNode node, TranslationContext context) {
        String name = node.getAttribute("name");
        String seqName = name != null ? name.toUpperCase() : "SEQ_ID";

        // Derive the entity name this sequence likely belongs to
        // e.g. SEQ_CUSTOMER_ID -> Customer, SEQ_LOAN_ID -> Loan
        String entityHint = deriveEntityHint(seqName);

        String snippet = String.join("\n",
            "// SEQUENCE: " + seqName + " -> JPA @SequenceGenerator",
            "//",
            "// Apply to the @Id field of the " + entityHint + " entity:",
            "//",
            "// @Id",
            "// @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = \"" + seqName + "_GEN\")",
            "// @SequenceGenerator(name = \"" + seqName + "_GEN\",",
            "//                    sequenceName = \"" + seqName + "\",",
            "//                    allocationSize = 1)",
            "// private Long id;"
        );

        return TranslationOutcome.translated(snippet);
    }

    private static String deriveEntityHint(String seqName) {
        // SEQ_CUSTOMER_ID -> Customer, SEQ_LOAN_ID -> Loan, SEQ_AUDIT_ID -> Audit
        String stripped = seqName.replaceFirst("^SEQ_", "").replaceFirst("_ID$", "");
        if (stripped.isBlank()) return "Entity";
        StringBuilder sb = new StringBuilder();
        boolean cap = true;
        for (char c : stripped.toCharArray()) {
            if (c == '_') { cap = true; }
            else if (cap) { sb.append(Character.toUpperCase(c)); cap = false; }
            else { sb.append(Character.toLowerCase(c)); }
        }
        return sb.toString();
    }
}
