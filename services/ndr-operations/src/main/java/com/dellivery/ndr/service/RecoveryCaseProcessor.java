package com.dellivery.ndr.service;

import com.dellivery.ndr.repository.NdrInboxRepository;
import com.dellivery.ndr.repository.NdrInboxRepository.InboxEvent;
import com.dellivery.ndr.repository.RecoveryCaseRepository;

import org.springframework.stereotype.Service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Service
public class RecoveryCaseProcessor {

    private final RecoveryCaseRepository repository;
    private final NdrInboxRepository inboxRepository;
    private final CasePriorityService priorityService;
    private final ObjectMapper objectMapper;

    public RecoveryCaseProcessor(
            RecoveryCaseRepository repository,
            NdrInboxRepository inboxRepository,
            CasePriorityService priorityService,
            ObjectMapper objectMapper
    ) {
        this.repository = repository;
        this.inboxRepository = inboxRepository;
        this.priorityService = priorityService;
        this.objectMapper = objectMapper;
    }

    public UUID process(InboxEvent event) {

        JsonNode root = objectMapper.readTree(
                event.payload()
        );

        JsonNode ndr = root.path("ndr");
        JsonNode customer = ndr.path("customer");
        JsonNode address = ndr.path("address");

        String ndrId = requiredText(ndr, "ndr_id");

        if (!event.ndrId().equals(ndrId)) {
            throw new IllegalArgumentException(
                    "NDR identifier mismatch"
            );
        }

        String brandName = requiredText(ndr, "brand");
        String awb = requiredText(ndr, "awb");
        String reasonCode = requiredText(
                ndr, "reason_code"
        );

        String phone = requiredText(customer, "phone")
                .replaceAll("[\\s()\\-]", "");

        if (!phone.matches("\\+?[0-9]{7,15}")) {
            throw new IllegalArgumentException(
                    "Invalid customer phone"
            );
        }

        JsonNode attemptNode = ndr.path("attempt_no");

        if (!attemptNode.isIntegralNumber() ||
                !attemptNode.canConvertToInt() ||
                attemptNode.asInt() <= 0) {
            throw new IllegalArgumentException(
                    "Invalid attempt number"
            );
        }

        int attemptNo = attemptNode.asInt();

        OffsetDateTime attemptedAt =
                OffsetDateTime.parse(
                        requiredText(ndr, "attempted_at")
                );

        String paymentMode = requiredText(
                ndr, "payment_mode"
        );

        JsonNode amountNode = ndr.path("cod_amount");

        if (!amountNode.isNumber()) {
            throw new IllegalArgumentException(
                    "Invalid COD amount"
            );
        }

        BigDecimal codAmount = amountNode.decimalValue();

        if (codAmount.signum() < 0) {
            throw new IllegalArgumentException(
                    "Negative COD amount"
            );
        }

        JsonNode itemsNode = ndr.path("items");

        String items = itemsNode.isArray()
                ? itemsNode.toString()
                : "[]";

        String line1 = requiredText(address, "line1");
        String city = requiredText(address, "city");
        String pincode = requiredText(address, "pincode");

        UUID brandId = repository.findOrCreateBrand(
                event.connectionId(),
                brandName
        );

        UUID customerId =
                repository.findOrCreateCustomer(
                        brandId,
                        optionalText(customer, "name"),
                        phone,
                        optionalText(
                                customer,
                                "preferred_language"
                        )
                );

        UUID shipmentId =
                repository.findOrCreateShipment(
                        event.connectionId(),
                        brandId,
                        customerId,
                        awb,
                        paymentMode,
                        codAmount,
                        items,
                        attemptedAt
                );

        UUID addressId = repository.createAddress(
                shipmentId,
                event.eventId(),
                line1,
                optionalText(address, "landmark"),
                city,
                pincode
        );

        int priorityScore =
                priorityService.calculate(attemptNo);

        UUID caseId = repository.createCase(
                event.eventId(),
                event.connectionId(),
                ndrId,
                shipmentId,
                addressId,
                reasonCode,
                optionalText(ndr, "courier_remark"),
                attemptNo,
                attemptedAt,
                priorityScore
        );

        inboxRepository.markProcessed(
                event.eventId()
        );

        return caseId;
    }

    private String requiredText(
            JsonNode node,
            String field
    ) {
        JsonNode value = node.path(field);

        if (!value.isTextual() ||
                value.asText().isBlank()) {
            throw new IllegalArgumentException(
                    "Missing or invalid field: " + field
            );
        }

        return value.asText().trim();
    }

    private String optionalText(
            JsonNode node,
            String field
    ) {
        JsonNode value = node.path(field);

        if (!value.isTextual() ||
                value.asText().isBlank()) {
            return null;
        }

        return value.asText().trim();
    }
}