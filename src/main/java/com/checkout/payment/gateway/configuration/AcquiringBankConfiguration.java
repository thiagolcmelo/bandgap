package com.checkout.payment.gateway.configuration;

import com.checkout.payment.gateway.application.port.AcquiringBank;
import com.checkout.payment.gateway.infrastructure.SimulatorBankClient;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Which adapter sits behind the acquiring bank port. */
@Configuration
public class AcquiringBankConfiguration {

  @Bean
  public AcquiringBank acquiringBank(
      RestClient.Builder builder,
      @Value("${bank.url}") String url,
      @Value("${bank.connect-timeout}") Duration connectTimeout,
      @Value("${bank.read-timeout}") Duration readTimeout,
      @Value("${bank.retry-pause}") Duration retryPause) {
    // HTTP/1.1: the JDK client would otherwise try to upgrade plain connections to HTTP/2.
    HttpClient client =
        HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(connectTimeout)
            .build();
    JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(client);
    requestFactory.setReadTimeout(readTimeout);
    return new SimulatorBankClient(
        builder.baseUrl(url).requestFactory(requestFactory).build(), retryPause);
  }
}
