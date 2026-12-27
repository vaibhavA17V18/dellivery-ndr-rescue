package com.dellivery.ndr.actions;
import java.util.Locale;
import java.util.Set;
public final class CustomerApproval {
    private CustomerApproval(){}
    public static String classify(String text){
        String value=text.strip().toLowerCase(Locale.ROOT).replaceAll("[.!?।]+$","").strip();
        if(Set.of("yes","y","yes please","yes, confirmed","yes confirmed","yes, confirm","yes that is correct","yes it is correct","that is correct","yes confirm","confirm","go ahead","yes go ahead","please proceed","haan","han","ha","haan sahi hai","haan kar do","ha kar do","haan bilkul","हाँ","हाँ सही है","हाँ कर दो","हां","ஆம்","சரி செய்யுங்கள்","ஆமாம்").contains(value))return "yes";
        if(Set.of("no","no edit","no, need changes","no, edit details","nahi","nahin","नहीं","नही","இல்லை").contains(value))return "no";
        return "other";
    }
}
