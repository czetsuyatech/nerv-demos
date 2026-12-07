package com.czetsuyatech.nerv.example.exception.web.controller;

import com.czetsuyatech.nerv.example.exception.error.PaymentErrorCode;
import com.czetsuyatech.nerv.exception.core.NervException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PaymentController {

  @GetMapping("/payments/{id}")
  public String findPayment(@PathVariable String id) {
    if ("404".equals(id)) {
      throw NervException.of(PaymentErrorCode.PAYMENT_NOT_FOUND);
    }

    if ("timeout".equals(id)) {
      throw NervException.of(PaymentErrorCode.PAYMENT_TIMEOUT);
    }

    if ("error".equals(id)) {
      throw new RuntimeException("Unexpected failure");
    }

    return "Payment found: " + id;
  }
  @PostMapping("/payments/validate")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void validatePayment(@Valid @RequestBody PaymentRequest request) {
    // MVC validates the sample request before this method runs.
  }

  public record PaymentRequest(@NotBlank String reference, @Positive long amountInMinorUnits) {
  }
}
