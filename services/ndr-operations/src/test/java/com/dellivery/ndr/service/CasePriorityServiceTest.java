package com.dellivery.ndr.service;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.time.OffsetDateTime;
class CasePriorityServiceTest {
 @Test void urgencyBoundaries(){
  var p=new CasePriorityService();var now=OffsetDateTime.parse("2026-12-25T20:00:00+05:30");
  assertEquals(CasePriorityService.Urgency.NORMAL,p.calculateEffective(2,now.minusSeconds(1499),now).urgency());
  assertEquals(CasePriorityService.Urgency.URGENT,p.calculateEffective(2,now.minusSeconds(1500),now).urgency());
  assertEquals(CasePriorityService.Urgency.URGENT,p.calculateEffective(2,now.minusSeconds(1799),now).urgency());
  assertEquals(CasePriorityService.Urgency.CRITICAL,p.calculateEffective(2,now.minusSeconds(1800),now).urgency());
  assertEquals(300,p.calculate(3));
  assertThrows(IllegalArgumentException.class,()->p.calculate(0));
 }
}
