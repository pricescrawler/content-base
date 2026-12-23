package io.github.pricescrawler.content.common.util;

import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RestClientTest {

    @Test
    void errorResponsesStillReturnTheBody() {
        var webClient = WebClient.builder()
                .baseUrl("https://shop.example")
                .exchangeFunction(request -> Mono.just(ClientResponse.create(HttpStatus.FORBIDDEN)
                        .request(new MockClientHttpRequest(HttpMethod.GET, URI.create("https://shop.example/search")))
                        .body("challenge page").build()))
                .build();

        var body = new RestClient<String>(webClient, 5, 0)
                .getMonoRequest("/search", new LinkedMultiValueMap<>(), new LinkedMultiValueMap<>(), new ParameterizedTypeReference<>() {
                })
                .block();

        assertEquals("challenge page", body);
    }
}
