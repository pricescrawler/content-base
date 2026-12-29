package io.github.pricescrawler.content.repository.product;

import io.github.pricescrawler.content.common.dao.catalog.LocaleDao;
import io.github.pricescrawler.content.common.dao.product.PriceDao;
import io.github.pricescrawler.content.common.dao.product.ProductHistoryDao;
import io.github.pricescrawler.content.common.dao.product.incident.ProductIncidentDao;
import io.github.pricescrawler.content.common.dto.product.ProductDto;
import io.github.pricescrawler.content.common.dto.product.search.SearchProductsDto;
import io.github.pricescrawler.content.repository.catalog.CatalogDataService;
import io.github.pricescrawler.content.repository.product.config.ProductDataConfig;
import io.github.pricescrawler.content.repository.product.history.ProductHistoryDataRepository;
import io.github.pricescrawler.content.repository.product.history.SimpleProductHistoryDataService;
import io.github.pricescrawler.content.repository.product.incident.ProductIncidentDataRepository;
import io.github.pricescrawler.content.repository.product.incident.SimpleProductIncidentDataService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProductIncidentFlowTest {
    private static final String ID = "pt.store.123";

    private final CatalogDataService catalogs = mock(CatalogDataService.class);
    private final ProductHistoryDataRepository histories = mock(ProductHistoryDataRepository.class);
    private final ProductIncidentDataRepository incidents = mock(ProductIncidentDataRepository.class);
    private final SimpleProductIncidentDataService incidentService =
            new SimpleProductIncidentDataService(new ProductDataConfig(), catalogs, histories, incidents);
    private final SimpleProductHistoryDataService historyService =
            new SimpleProductHistoryDataService(new ProductDataConfig(), catalogs, incidentService, histories);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(historyService, "isProductIncidentEnabled", true);
        when(catalogs.findLocaleById("pt")).thenReturn(Mono.just(LocaleDao.builder().id("pt").timezone("Europe/Lisbon").build()));
        when(histories.save(any())).thenAnswer(call -> Mono.just(call.getArgument(0)));
        when(incidents.save(any())).thenAnswer(call -> Mono.just(call.getArgument(0)));
    }

    @Test
    void newUrlUpdatesTheHistoryInsteadOfOpeningAnIncident() {
        var stored = stored("https://store.pt/old-slug-123");
        when(histories.findById(ID)).thenReturn(Mono.just(stored));

        historyService.saveSearchResult(search(product("https://store.pt/new-slug-123", "2,99 €", "2026-12-20T10:00:00Z")), "milk").block();

        verify(incidents, never()).save(any());
        assertEquals("https://store.pt/new-slug-123", stored.getProductUrl());
        assertEquals("2,99 €", stored.getPrices().getLast().getRegularPrice());
    }

    @Test
    void newProductIsOnlyStoredWithAPrice() {
        when(histories.findById(ID)).thenReturn(Mono.empty());

        historyService.saveSearchResult(search(product("https://store.pt/x", "", "2026-12-20T10:00:00Z")), "milk").block();
        verify(histories, never()).save(any());

        historyService.saveSearchResult(search(product("https://store.pt/x", "1,00 €", "2026-12-20T10:00:00Z")), "milk").block();
        verify(histories).save(any());
    }

    @Test
    void mismatchAfterAClosedIncidentStartsANewOne() {
        var closed = ProductIncidentDao.builder().id(ID)
                .products(new ArrayList<>(List.of(product("https://store.pt/x", "1,00 €", "2026-11-01T10:00:00Z"))))
                .build().closed();
        when(incidents.findById(ID)).thenReturn(Mono.just(closed));
        var renamed = product("https://store.pt/x", "2,50 €", "2026-12-20T10:00:00Z");
        renamed.setName("Other name");

        incidentService.saveIncident(stored("https://store.pt/x"), renamed, "milk").block();

        var saved = ArgumentCaptor.forClass(ProductIncidentDao.class);
        verify(incidents).save(saved.capture());
        assertFalse(saved.getValue().isClosed());
        assertEquals(List.of(renamed), saved.getValue().getProducts());
    }

    @Test
    void mergeKeepsTheIncidentSearchTerms() {
        var stored = stored("https://store.pt/x");
        var incident = ProductIncidentDao.builder().id(ID)
                .products(new ArrayList<>(List.of(product("https://store.pt/x", "2,50 €", "2026-12-20T10:00:00Z"))))
                .searchTerms(List.of("leite meio gordo"))
                .build();
        when(incidents.findById(ID)).thenReturn(Mono.just(incident));
        when(histories.findById(ID)).thenReturn(Mono.just(stored));

        assertTrue(incidentService.closeIncident(ID, true).block());
        assertEquals(List.of("milk", "leite meio gordo"), stored.getSearchTerms());
    }

    private static ProductHistoryDao stored(String url) {
        var stored = new ProductHistoryDao("pt", "store", product(url, "1,00 €", "2026-11-01T10:00:00Z"));
        stored.setPrices(new ArrayList<>(List.of(new PriceDao(product(url, "1,00 €", "2026-11-01T10:00:00Z")))));
        stored.setSearchTerms(new ArrayList<>(List.of("milk")));
        return stored;
    }

    private static ProductDto product(String url, String price, String date) {
        return ProductDto.builder().reference("123").name("Milk").brand("Brand").productUrl(url)
                .regularPrice(price).date(date).data(Map.of()).build();
    }

    private static SearchProductsDto search(ProductDto product) {
        return new SearchProductsDto("pt", "store", List.of(product), Map.of());
    }
}
