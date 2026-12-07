package com.czetsuyatech.nerv.examples.event.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.czetsuyatech.nerv.event.model.Destination;
import com.czetsuyatech.nerv.event.model.EventId;
import com.czetsuyatech.nerv.event.model.EventMessage;
import com.czetsuyatech.nerv.event.model.EventPublication;
import com.czetsuyatech.nerv.event.publisher.EventPublisher;
import com.czetsuyatech.nerv.examples.event.payment.PaymentRequested;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class OrderCreatedHandlerTest {

  @Test
  void routesPaymentWithNewIdentityAndOriginalOrderCorrelation() {
    Instant now = Instant.parse("2026-01-01T00:00:00Z");
    UUID orderId = UUID.randomUUID();
    EventId incomingId = new EventId("incoming-event");
    EventPublisher publisher = mock(EventPublisher.class);
    var handler = new OrderCreatedHandler(publisher, Clock.fixed(now, ZoneOffset.UTC));

    handler.handle(new EventMessage<>(incomingId, "order.created", now.minusSeconds(1), "orders",
        "order-correlation", new OrderCreated(orderId, "CUST-001", now.minusSeconds(1))));

    ArgumentCaptor<EventPublication<PaymentRequested>> publication = ArgumentCaptor.captor();
    verify(publisher).publish(publication.capture());
    assertThat(publication.getValue().destination()).isEqualTo(new Destination("payments-sqs"));
    assertThat(publication.getValue().orderingKey()).isEqualTo(orderId.toString());
    var payment = publication.getValue().event();
    assertThat(payment.id()).isNotEqualTo(incomingId);
    assertThat(payment.type()).isEqualTo("payment.requested");
    assertThat(payment.correlationId()).isEqualTo("order-correlation");
    assertThat(payment.timestamp()).isEqualTo(now);
    assertThat(payment.payload()).isEqualTo(new PaymentRequested(orderId, "CUST-001", now));
  }
}
