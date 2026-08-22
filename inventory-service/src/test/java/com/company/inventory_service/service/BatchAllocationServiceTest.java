package com.company.inventory_service.service;

import com.company.inventory_service.domain.Batch;
import com.company.inventory_service.domain.Product;
import com.company.inventory_service.domain.enums.ProductType;
import com.company.inventory_service.exception.ApiException;
import com.company.inventory_service.repository.BatchRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BatchAllocationServiceTest {

    @Mock
    private BatchRepository batchRepository;

    private BatchAllocationService service;

    private final UUID orgId = UUID.randomUUID();
    private final UUID productId = UUID.randomUUID();

    private Batch batch(String batchNo, LocalDate expiry, BigDecimal remaining) {
        Batch b = new Batch();
        b.setId(UUID.randomUUID());
        b.setOrganizationId(orgId);
        b.setProductId(productId);
        b.setBatchNo(batchNo);
        b.setExpiryDate(expiry);
        b.setRemainingQty(remaining);
        return b;
    }

    private Product batchTrackedProduct() {
        Product p = new Product();
        p.setId(productId);
        p.setOrganizationId(orgId);
        p.setType(ProductType.GOODS);
        p.setBatchTracked(true);
        return p;
    }

    @org.junit.jupiter.api.BeforeEach
    void setUp() {
        service = new BatchAllocationService(batchRepository);
    }

    @Test
    void nonBatchTrackedProduct_returnsSingleNullBatchAllocation() {
        Product product = new Product();
        product.setId(productId);
        product.setBatchTracked(false);

        List<BatchAllocationService.Allocation> plan = service.allocate(orgId, product, BigDecimal.TEN);

        assertThat(plan).containsExactly(new BatchAllocationService.Allocation(null, BigDecimal.TEN));
    }

    @Test
    void batchTracked_consumesEarliestExpiryFirst_untilSatisfied() {
        Batch soonest = batch("B1", LocalDate.now().plusDays(1), BigDecimal.valueOf(3));
        Batch later = batch("B2", LocalDate.now().plusDays(10), BigDecimal.valueOf(20));
        // repository is documented to already return FEFO order; the test supplies it pre-sorted.
        when(batchRepository.findConsumableFefo(orgId, productId)).thenReturn(List.of(soonest, later));

        List<BatchAllocationService.Allocation> plan = service.allocate(orgId, batchTrackedProduct(), BigDecimal.valueOf(5));

        assertThat(plan).hasSize(2);
        assertThat(plan.get(0).batchId()).isEqualTo(soonest.getId());
        assertThat(plan.get(0).qty()).isEqualByComparingTo("3");
        assertThat(plan.get(1).batchId()).isEqualTo(later.getId());
        assertThat(plan.get(1).qty()).isEqualByComparingTo("2");
        // fully drawn down from the first batch, partially from the second
        assertThat(soonest.getRemainingQty()).isEqualByComparingTo("0");
        assertThat(later.getRemainingQty()).isEqualByComparingTo("18");
    }

    @Test
    void batchTracked_insufficientBatchCoverage_throwsConflict() {
        Batch only = batch("B1", null, BigDecimal.valueOf(2));
        when(batchRepository.findConsumableFefo(orgId, productId)).thenReturn(List.of(only));

        assertThatThrownBy(() -> service.allocate(orgId, batchTrackedProduct(), BigDecimal.TEN))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode())
                .isEqualTo("BATCH_QUANTITY_INCONSISTENT");
    }
}
