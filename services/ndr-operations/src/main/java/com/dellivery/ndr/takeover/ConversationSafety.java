package com.dellivery.ndr.takeover;

import java.util.Set;
import java.util.regex.Pattern;

public final class ConversationSafety {
    private ConversationSafety(){}
    public static final int MAX_CLARIFICATIONS=4;
    private static final Pattern CHAT=Pattern.compile(
        "\\b(?:bro|buddy|dude|thanks|thank you|please help|already told|already sent|i told you(?: already)?|i (?:did|do|have|had|am|was|will|can|cannot|don't|dont)|you (?:did|do|have|said|keep|are|can|should)|what (?:now|next|to|should|do|is|about)|then what|why|how (?:do|can|should)|not working|again and again|same question|human|operator)\\b|^(?:done|ok(?:ay)?|yes|no|sure|correct|fine|great|hello|hi|hey|sorry|haan|nahi|sahi|bas|ho gaya|kar diya|ठीक है|हाँ|नहीं|हो गया|சரி|ஆமாம்|இல்லை)[.! ]*$|क्या करूं|फिर क्या|என்ன செய்வது",
        Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE|Pattern.UNICODE_CHARACTER_CLASS);
    public static boolean validAddress(String field,String value){
        if(value==null)return false;
        value=value.strip();
        if(field.equals("pincode"))return value.matches("[0-9]{6}");
        if(!Set.of("line1","landmark","city").contains(field))return false;
        if(value.length()<2||value.length()>120||value.codePoints().noneMatch(Character::isLetter))return false;
        if(value.matches("(?is).*(?:[@:?!\\n]|https?://).*")||CHAT.matcher(value).find())return false;
        if(Pattern.compile("(?iu)^(?:pin(?:\\s*code)?|picode|address|landmark|city)\\b|(?<!\\d)\\d{6}(?!\\d)").matcher(value).find())return false;
        return !field.equals("city")||value.codePoints().noneMatch(Character::isDigit);
    }
    public static boolean shouldHandoff(int count){return count>=MAX_CLARIFICATIONS;}
}
