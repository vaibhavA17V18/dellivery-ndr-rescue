package com.dellivery.ndr.actions;
import java.util.UUID;

/** Bind a WhatsApp reply to the conversation and the exact active proposal. */
public final class ConfirmationButton {
    private ConfirmationButton(){}
    public static String id(UUID conversation,String revision,boolean yes){
        if(revision==null||!revision.matches("(?:anomaly|[0-9a-fA-F-]{36})"))throw new IllegalArgumentException("Invalid confirmation revision");
        return "ndr:"+(yes?"yes":"no")+":"+conversation+":"+revision;
    }
    public static String answer(String button,UUID conversation,String revision){
        if(button==null||revision==null||revision.isBlank())return "";
        try{
            if(button.equals(id(conversation,revision,true)))return "yes";
            if(button.equals(id(conversation,revision,false)))return "no";
        }catch(IllegalArgumentException ignored){}
        return "";
    }
}
