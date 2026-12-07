package com.czetsuyatech.nerv.example.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.czetsuyatech.nerv.example.exception.kafka.PaymentKafkaConsumer;
import com.czetsuyatech.nerv.example.exception.kafka.PaymentMessage;
import com.czetsuyatech.nerv.exception.core.NervErrorHeaders;
import com.czetsuyatech.nerv.exception.event.NervErrorEvent;
import com.czetsuyatech.nerv.exception.event.NervErrorEventMapper;
import com.czetsuyatech.nerv.exception.event.NervEventErrorHeaders;
import com.czetsuyatech.nerv.exception.kafka.NervKafkaDlqPublisher;
import com.czetsuyatech.nerv.exception.kafka.NervKafkaErrorHandler;
import com.czetsuyatech.nerv.exception.kafka.NervKafkaHeaderMapper;
import feign.Client;
import feign.Request;
import feign.Response;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
    "spring.kafka.listener.auto-startup=false",
    "management.tracing.export.enabled=false",
    "resilience4j.retry.instances.default.wait-duration=1ms",
    "debug=false"
})
@AutoConfigureMockMvc
class ExceptionDemoContextTest {

  @Autowired MockMvc mvc;
  @Autowired ProviderTransport provider;
  @Autowired NervErrorEventMapper errorEventMapper;
  private final KafkaTemplate<String, NervErrorEvent> kafkaTemplate = mock();

  @Test
  void starterMapsDemoFailuresToTheirHttpContract() throws Exception {
    mvc.perform(get("/payments/123")).andExpect(status().isOk())
        .andExpect(content().string("Payment found: 123"));

    mvc.perform(get("/payments/404")).andExpect(status().isNotFound())
        .andExpect(header().string(NervErrorHeaders.ERROR_CODE, "PAYMENT_NOT_FOUND"))
        .andExpect(header().string(NervErrorHeaders.ERROR_RETRYABLE, "false"))
        .andExpect(jsonPath("$.category").value("BUSINESS"))
        .andExpect(jsonPath("$.retryable").value(false));

    mvc.perform(get("/payments/timeout")).andExpect(status().isGatewayTimeout())
        .andExpect(header().string(NervErrorHeaders.ERROR_RETRYABLE, "true"))
        .andExpect(jsonPath("$.code").value("PAYMENT_TIMEOUT"))
        .andExpect(jsonPath("$.status").value(504))
        .andExpect(jsonPath("$.path").value("/payments/timeout"));

    mvc.perform(get("/payments/error")).andExpect(status().isInternalServerError());
  }

  @Test
  void starterReportsValidationFailuresByField() throws Exception {
    mvc.perform(post("/payments/validate").contentType(MediaType.APPLICATION_JSON).content("""
        {"reference":"","amountInMinorUnits":0}
        """))
        .andExpect(status().isBadRequest())
        .andExpect(header().string(NervErrorHeaders.ERROR_CODE, "VALIDATION_ERROR"))
        .andExpect(jsonPath("$.details.errors.reference").isNotEmpty())
        .andExpect(jsonPath("$.details.errors.amountInMinorUnits").isNotEmpty());

    mvc.perform(post("/payments/validate").contentType(MediaType.APPLICATION_JSON).content("""
        {"reference":"PAY-1","amountInMinorUnits":1200}
        """)).andExpect(status().isNoContent());
  }

  @Test
  void feignPreservesRemoteBusinessErrorWithoutRetrying() throws Exception {
    mvc.perform(get("/feign/payments/not-found")).andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("PAYMENT_NOT_FOUND"))
        .andExpect(jsonPath("$.retryable").value(false))
        .andExpect(jsonPath("$.path").value("/feign/payments/not-found"))
        .andExpect(jsonPath("$.details.providerReference").value("payment-404"));

    assertThat(provider.notFoundCalls.get()).isEqualTo(1);
  }

  @Test
  void retryableProviderErrorIsRetriedUntilSuccess() throws Exception {
    mvc.perform(get("/feign/retry/timeout")).andExpect(status().isOk())
        .andExpect(content().string("Payment provider succeeded on attempt 3"));

    assertThat(provider.timeoutCalls.get()).isEqualTo(3);
  }

  @Test
  void failingPaymentPublishesAnErrorEventToTheDeadLetterTopic() {
    when(kafkaTemplate.send(argThat((ProducerRecord<String, NervErrorEvent> record) ->
        "payments.dlq".equals(record.topic())))).thenReturn(CompletableFuture.completedFuture(null));
    var payment = new PaymentMessage("payment-failed", "FAIL");

    paymentConsumer().consume(payment, new ConsumerRecord<>("payments", 0, 0, payment.paymentId(), payment));

    ArgumentCaptor<ProducerRecord<String, NervErrorEvent>> sent = ArgumentCaptor.captor();
    verify(kafkaTemplate).send(sent.capture());
    var record = sent.getValue();
    assertThat(record.topic()).isEqualTo("payments.dlq");
    assertThat(record.key()).isEqualTo("payment-failed");
    var event = record.value();
    assertThat(event.topic()).isEqualTo("payments");
    assertThat(event.source()).isEqualTo("nerv-exception-demo");
    assertThat(event.code()).isEqualTo("PAYMENT_TIMEOUT");
    assertThat(event.retryable()).isTrue();
    assertThat(new String(record.headers().lastHeader(NervEventErrorHeaders.ERROR_CODE).value(),
        StandardCharsets.UTF_8)).isEqualTo("PAYMENT_TIMEOUT");
  }

  @Test
  void healthyPaymentDoesNotPublishADeadLetter() {
    var payment = new PaymentMessage("payment-ok", "PROCESSING");

    paymentConsumer().consume(payment, new ConsumerRecord<>("payments", 0, 0, payment.paymentId(), payment));

    verifyNoInteractions(kafkaTemplate);
  }

  private PaymentKafkaConsumer paymentConsumer() {
    var publisher = new NervKafkaDlqPublisher(kafkaTemplate, new NervKafkaHeaderMapper());
    return new PaymentKafkaConsumer(new NervKafkaErrorHandler(errorEventMapper, publisher, "nerv-exception-demo", ".dlq"));
  }

  @TestConfiguration(proxyBeanMethods = false)
  static class TransportConfiguration {

    @Bean
    ProviderTransport providerTransport() {
      return new ProviderTransport();
    }
  }

  // Replace only Feign's transport. The decoder, error handler and retry policy run as configured.
  static class ProviderTransport implements Client {

    private final AtomicInteger notFoundCalls = new AtomicInteger();
    private final AtomicInteger timeoutCalls = new AtomicInteger();

    @Override
    public Response execute(Request request, Request.Options options) {
      if (request.url().endsWith("/provider/payments/not-found")) {
        notFoundCalls.incrementAndGet();
        return json(request, 404, """
            {"code":"PAYMENT_NOT_FOUND","message":"Payment was not found","status":404,
             "category":"BUSINESS","retryable":false,"path":"/provider/payments/not-found",
             "details":{"providerReference":"payment-404"}}
            """);
      }
      if (request.url().endsWith("/provider/retry/payments/timeout")) {
        if (timeoutCalls.incrementAndGet() < 3) {
          return json(request, 504, """
              {"code":"PAYMENT_TIMEOUT","message":"Payment provider timed out","status":504,
               "category":"INTEGRATION","retryable":true}
              """);
        }
        return Response.builder().request(request).status(200)
            .headers(Map.of("Content-Type", List.of("text/plain")))
            .body("Payment provider succeeded on attempt 3", StandardCharsets.UTF_8).build();
      }
      throw new AssertionError("Unexpected Feign request " + request.url());
    }

    private Response json(Request request, int status, String body) {
      return Response.builder().request(request).status(status)
          .headers(Map.of("Content-Type", List.of("application/json")))
          .body(body, StandardCharsets.UTF_8).build();
    }
  }
}
