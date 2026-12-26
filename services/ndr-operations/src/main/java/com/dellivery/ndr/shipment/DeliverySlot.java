package com.dellivery.ndr.shipment;
import java.time.*;
import java.util.Set;
public final class DeliverySlot {
    private DeliverySlot(){}
    public static boolean valid(LocalDate day,LocalDate today,String slot){
        return !day.isBefore(today)&&!day.isAfter(today.plusDays(3))&&day.getDayOfWeek()!=DayOfWeek.SUNDAY&&Set.of("morning","afternoon","evening").contains(slot);
    }
}
