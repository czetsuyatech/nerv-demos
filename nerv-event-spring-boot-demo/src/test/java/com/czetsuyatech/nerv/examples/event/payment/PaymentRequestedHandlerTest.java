package com.czetsuyatech.nerv.examples.event.payment;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.czetsuyatech.nerv.event.exception.EventRetryableException;
import com.czetsuyatech.nerv.event.model.EventId;
import com.czetsuyatech.nerv.event.model.EventMessage;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PaymentRequestedHandlerTest {

  private final PaymentFailureSwitch recovery = new PaymentFailureSwitch(false);
  private final PaymentRequestedHandler handler = new PaymentRequestedHandler(recovery);

  @Test
  void retryableFailureIsScopedToEachEventId() {
    var first = payment("first", "RETRY-ONCE");
    var second = payment("second", "RETRY-ONCE");

    assertThatThrownBy(() -> handler.handle(first)).isInstanceOf(EventRetryableException.class);
    assertThatCode(() -> handler.handle(first)).doesNotThrowAnyException();
    assertThatThrownBy(() -> handler.handle(second)).isInstanceOf(EventRetryableException.class);
  }

  @Test
  void terminalFailureRequiresExplicitRecovery() {
    var ordinary = payment("ordinary", "CUST-001");
    var failed = payment("failed", "FAIL-PERMANENT");

    assertThatCode(() -> handler.handle(ordinary)).doesNotThrowAnyException();
    assertThatThrownBy(() -> handler.handle(failed)).isExactlyInstanceOf(IllegalStateException.class);
    recovery.allowPermanentFailureRecovery();
    assertThatCode(() -> handler.handle(failed)).doesNotThrowAnyException();
  }

  private EventMessage<PaymentRequested> payment(String eventId, String customerId) {
    Instant now = Instant.parse("2026-01-01T00:00:00Z");
    return new EventMessage<>(new EventId(eventId), "payment.requested", now, "orders", "correlation",
        new PaymentRequested(UUID.randomUUID(), customerId, now));
  }
}
