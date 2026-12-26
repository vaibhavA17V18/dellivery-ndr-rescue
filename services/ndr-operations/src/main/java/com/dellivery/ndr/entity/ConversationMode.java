package com.dellivery.ndr.entity;
public enum ConversationMode {
    AI,HUMAN,CLOSED;
    public boolean acceptsAutomaticReplies(){return this==AI;}
}
