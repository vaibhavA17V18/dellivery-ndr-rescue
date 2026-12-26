package com.dellivery.ndr.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Repository
public class RecoveryCaseRepository {

    private final JdbcTemplate jdbc;

    public RecoveryCaseRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public UUID findOrCreateBrand(
            UUID connectionId,
            String name
    ) {
        return jdbc.queryForObject("""
            INSERT INTO ndr.brands (
                connection_id, name
            )
            VALUES (?, ?)
            ON CONFLICT (connection_id, name)
            DO UPDATE SET name = EXCLUDED.name
            RETURNING id
            """,
                UUID.class,
                connectionId,
                name
        );
    }

    public UUID findOrCreateCustomer(
            UUID brandId,
            String name,
            String phone,
            String language
    ) {
        return jdbc.queryForObject("""
            INSERT INTO ndr.customers (
                brand_id,
                name,
                phone,
                preferred_language
            )
            VALUES (?, ?, ?, ?)
            ON CONFLICT (brand_id, phone)
            DO UPDATE SET phone = EXCLUDED.phone
            RETURNING id
            """,
                UUID.class,
                brandId,
                name,
                phone,
                language
        );
    }

    public UUID findOrCreateShipment(
            UUID connectionId,
            UUID brandId,
            UUID customerId,
            String awb,
            String paymentMode,
            BigDecimal codAmount,
            String items,
            OffsetDateTime attemptedAt
    ) {
        jdbc.update("""
            INSERT INTO ndr.shipments (
                connection_id,
                brand_id,
                customer_id,
                awb,
                payment_mode,
                cod_amount,
                items,
                last_attempted_at
            )
            VALUES (
                ?, ?, ?, ?, ?, ?,
                CAST(? AS JSONB), ?
            )
            ON CONFLICT (connection_id, awb)
            DO NOTHING
            """,
                connectionId,
                brandId,
                customerId,
                awb,
                paymentMode,
                codAmount,
                items,
                attemptedAt
        );

        UUID shipmentId = jdbc.queryForObject("""
            SELECT id
            FROM ndr.shipments
            WHERE connection_id = ?
              AND awb = ?
              AND brand_id = ?
              AND customer_id = ?
            """,
                UUID.class,
                connectionId,
                awb,
                brandId,
                customerId
        );

        jdbc.update("""
            UPDATE ndr.shipments
            SET last_attempted_at = ?
            WHERE id = ?
              AND last_attempted_at < ?
            """,
                attemptedAt,
                shipmentId,
                attemptedAt
        );

        return shipmentId;
    }

    public UUID createAddress(
            UUID shipmentId,
            UUID eventId,
            String line1,
            String landmark,
            String city,
            String pincode
    ) {
        return jdbc.queryForObject("""
            INSERT INTO ndr.addresses (
                shipment_id,
                source_event_id,
                line1,
                landmark,
                city,
                pincode
            )
            VALUES (?, ?, ?, ?, ?, ?)
            ON CONFLICT (source_event_id)
            DO UPDATE SET
                source_event_id = EXCLUDED.source_event_id
            RETURNING id
            """,
                UUID.class,
                shipmentId,
                eventId,
                line1,
                landmark,
                city,
                pincode
        );
    }

    public UUID createCase(
            UUID eventId,
            UUID connectionId,
            String ndrId,
            UUID shipmentId,
            UUID addressId,
            String reasonCode,
            String courierRemark,
            int attemptNo,
            OffsetDateTime attemptedAt,
            int priorityScore
    ) {
        UUID caseId = jdbc.queryForObject("""
            INSERT INTO ndr.cases (
                source_event_id,
                connection_id,
                ndr_id,
                shipment_id,
                address_id,
                reason_code,
                courier_remark,
                attempt_no,
                attempted_at,
                priority_score
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (connection_id, ndr_id)
            DO UPDATE SET ndr_id = EXCLUDED.ndr_id
            RETURNING id
            """,
                UUID.class,
                eventId,
                connectionId,
                ndrId,
                shipmentId,
                addressId,
                reasonCode,
                courierRemark,
                attemptNo,
                attemptedAt,
                priorityScore
        );
        jdbc.update("""
            INSERT INTO ndr.timeline(case_id,kind,detail)
            SELECT ?, 'NDR_INGESTED', jsonb_build_object('reason',CAST(? AS TEXT),'attempt',CAST(? AS INTEGER),'attempted_at',CAST(? AS TIMESTAMPTZ))
            WHERE NOT EXISTS(SELECT 1 FROM ndr.timeline WHERE case_id=? AND kind='NDR_INGESTED')
            """,caseId,reasonCode,attemptNo,attemptedAt,caseId);
        return caseId;
    }
}