package com.dellivery.ndr.dto;
import tools.jackson.databind.JsonNode;
public record CustomerTurn(String text) {
    public static CustomerTurn from(JsonNode body){return new CustomerTurn(body.path("text").asText());}
}
