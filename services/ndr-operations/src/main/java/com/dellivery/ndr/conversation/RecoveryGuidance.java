package com.dellivery.ndr.conversation;

import java.util.regex.Pattern;
import tools.jackson.databind.node.ObjectNode;

/** A bounded, progress-aware escalation policy. Never grants write authorization. */
final class RecoveryGuidance {
    private RecoveryGuidance(){}
    private static final Pattern FRUSTRATED=Pattern.compile("(?iu)\\b(?:frustrated|annoyed|unhappy|not helping|not helpful|you keep asking|i told you already|already told you|same question|wasting (?:my )?time|fed up|baar baar|bar bar|kitni baar|pareshan)\\b|बार बार|बार-बार|परेशान|எரிச்சல்");
    static boolean frustrated(String text,boolean contextual){return contextual||FRUSTRATED.matcher(text).find();}
    static boolean shouldEscalate(int stalled,boolean unhappy,boolean offered){
        return stalled>=4 || (offered&&(unhappy||stalled>=3));
    }
    static boolean offerGuidance(int stalled,boolean unhappy){return unhappy||stalled>=2;}
    static void progress(ObjectNode state){
        state.put("clarification_count",0);
        state.remove("guidance_offered");
    }
}
