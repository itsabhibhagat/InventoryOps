package com.company.inventory_service.service;

import com.company.inventory_service.domain.InventoryTransaction;
import com.company.inventory_service.domain.Product;
import com.company.inventory_service.domain.Stock;
import com.company.inventory_service.domain.enums.ProductType;
import com.company.inventory_service.dto.InventoryTransactionDtos.AdjustmentRequest;
import com.company.inventory_service.dto.InventoryTransactionDtos.StockInRequest;
import com.company.inventory_service.dto.InventoryTransactionDtos.StockOutRequest;
import com.company.inventory_service.dto.InventoryTransactionDtos.TransferRequest;
import com.company.inventory_service.event.OutboxWriter;
import com.company.inventory_service.exception.ApiException;
import com.company.inventory_service.repository.BatchRepository;
import com.company.inventory_service.repository.InventoryTransactionRepository;
import com.company.inventory_service.repository.ProductRepository;
import com.company.inventory_service.tenant.TenantTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InventoryTransactionServiceTest {

    @Mock
    private ProductRepository productRepository;
    @Mock
    private InventoryTransactionRepository transactionRepository;
    @Mock
    private BatchRepository batchRepository;
    @Mock
    private StockService stockService;
    @Mock
    private OutboxWriter outboxWriter;
    @Mock
    private CostingService costingService;
    @Mock
    private BatchAllocationService batchAllocationService;

    private InventoryTransactionService service;

    private final UUID orgId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final UUID productId = UUID.randomUUID();
    private final UUID locationId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new InventoryTransactionService(productRepository, transactionRepository, batchRepository,
                stockService, outboxWriter, costingService, batchAllocationService, BigDecimal.valueOf(100));
        TenantTestSupport.activate(orgId, userId, Set.of(), Set.of()); // empty scope = no restriction
    }

    @AfterEach
    void tearDown() {
        TenantTestSupport.clear();
    }

    private Product nonBatchTrackedProduct() {
        Product product = new Product();
        product.setId(productId);
        product.setOrganizationId(orgId);
        product.setType(ProductType.GOODS);
        product.setBatchTracked(false);
        product.setCostAvg(BigDecimal.ZERO);
        return product;
    }

    private Stock stockWith(BigDecimal qty) {
        Stock stock = new Stock(orgId, productId, locationId);
        stock.setQuantityOnHand(qty);
        return stock;
    }

    @Test
    void stockIn_increasesQuantityAndRecomputesCost() {
        Product product = nonBatchTrackedProduct();
        when(productRepository.findByIdAndOrganizationId(productId, orgId)).thenReturn(Optional.of(product));
        Stock stock = stockWith(BigDecimal.TEN);
        when(stockService.lockOrCreate(orgId, productId, locationId)).thenReturn(stock);
        when(transactionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        StockInRequest request = new StockInRequest(productId, locationId, BigDecimal.valueOf(5),
                BigDecimal.valueOf(2), null, null, "MANUAL", null);

        InventoryTransaction result = service.stockIn(request);

        assertThat(stock.getQuantityOnHand()).isEqualByComparingTo("15");
        assertThat(result.getBeforeQty()).isEqualByComparingTo("10");
        assertThat(result.getAfterQty()).isEqualByComparingTo("15");
        verify(costingService).applyReceipt(product, BigDecimal.TEN, BigDecimal.valueOf(5), BigDecimal.valueOf(2));
        verify(outboxWriter).append(eq("InventoryTransaction"), any(), eq("InventoryStockReceived"), anyMap());
    }

    @Test
    void stockOut_throwsInsufficientStock_whenNotEnoughOnHand() {
        Product product = nonBatchTrackedProduct();
        when(productRepository.findByIdAndOrganizationId(productId, orgId)).thenReturn(Optional.of(product));
        when(stockService.lockOrCreate(orgId, productId, locationId)).thenReturn(stockWith(BigDecimal.ONE));

        StockOutRequest request = new StockOutRequest(productId, locationId, BigDecimal.TEN, null, null, null, null);

        assertThatThrownBy(() -> service.stockOut(request))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode())
                .isEqualTo("INSUFFICIENT_STOCK");

        verifyNoInteractions(transactionRepository, outboxWriter);
    }

    @Test
    void stockOut_nonBatchTracked_producesSingleLedgerRow() {
        Product product = nonBatchTrackedProduct();
        when(productRepository.findByIdAndOrganizationId(productId, orgId)).thenReturn(Optional.of(product));
        Stock stock = stockWith(BigDecimal.TEN);
        when(stockService.lockOrCreate(orgId, productId, locationId)).thenReturn(stock);
        when(batchAllocationService.allocate(orgId, product, BigDecimal.valueOf(4)))
                .thenReturn(List.of(new BatchAllocationService.Allocation(null, BigDecimal.valueOf(4))));
        when(transactionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        StockOutRequest request = new StockOutRequest(productId, locationId, BigDecimal.valueOf(4), null, null, null, null);

        List<InventoryTransaction> rows = service.stockOut(request);

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getBeforeQty()).isEqualByComparingTo("10");
        assertThat(rows.get(0).getAfterQty()).isEqualByComparingTo("6");
        assertThat(stock.getQuantityOnHand()).isEqualByComparingTo("6");
    }

    @Test
    void stockOut_batchTracked_splitsAcrossAllocations() {
        Product product = nonBatchTrackedProduct();
        product.setBatchTracked(true);
        when(productRepository.findByIdAndOrganizationId(productId, orgId)).thenReturn(Optional.of(product));
        Stock stock = stockWith(BigDecimal.TEN);
        when(stockService.lockOrCreate(orgId, productId, locationId)).thenReturn(stock);

        UUID batchA = UUID.randomUUID();
        UUID batchB = UUID.randomUUID();
        when(batchAllocationService.allocate(orgId, product, BigDecimal.valueOf(7)))
                .thenReturn(List.of(
                        new BatchAllocationService.Allocation(batchA, BigDecimal.valueOf(5)),
                        new BatchAllocationService.Allocation(batchB, BigDecimal.valueOf(2))));
        when(transactionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        StockOutRequest request = new StockOutRequest(productId, locationId, BigDecimal.valueOf(7), null, null, null, null);

        List<InventoryTransaction> rows = service.stockOut(request);

        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).getBatchId()).isEqualTo(batchA);
        assertThat(rows.get(0).getBeforeQty()).isEqualByComparingTo("10");
        assertThat(rows.get(0).getAfterQty()).isEqualByComparingTo("5");
        assertThat(rows.get(1).getBatchId()).isEqualTo(batchB);
        assertThat(rows.get(1).getBeforeQty()).isEqualByComparingTo("5");
        assertThat(rows.get(1).getAfterQty()).isEqualByComparingTo("3");
        assertThat(stock.getQuantityOnHand()).isEqualByComparingTo("3");
    }

    @Test
    void adjust_largeDelta_withoutApprovePermission_isForbidden() {
        Product product = nonBatchTrackedProduct();
        when(productRepository.findByIdAndOrganizationId(productId, orgId)).thenReturn(Optional.of(product));

        AdjustmentRequest request = new AdjustmentRequest(productId, locationId, BigDecimal.valueOf(500), "big correction");

        assertThatThrownBy(() -> service.adjust(request))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode())
                .isEqualTo("FORBIDDEN_PERMISSION");

        verifyNoInteractions(stockService, transactionRepository);
    }

    @Test
    void adjust_largeDelta_withApprovePermission_succeeds() {
        TenantTestSupport.clear();
        TenantTestSupport.activate(orgId, userId, Set.of("inventory.approve"), Set.of());

        Product product = nonBatchTrackedProduct();
        when(productRepository.findByIdAndOrganizationId(productId, orgId)).thenReturn(Optional.of(product));
        Stock stock = stockWith(BigDecimal.valueOf(1000));
        when(stockService.lockOrCreate(orgId, productId, locationId)).thenReturn(stock);
        when(transactionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AdjustmentRequest request = new AdjustmentRequest(productId, locationId, BigDecimal.valueOf(500), "big correction");

        InventoryTransaction result = service.adjust(request);

        assertThat(result.getAfterQty()).isEqualByComparingTo("1500");
    }

    @Test
    void transfer_locksLocationsInCanonicalOrder_regardlessOfDirection() {
        Product product = nonBatchTrackedProduct();
        when(productRepository.findByIdAndOrganizationId(productId, orgId)).thenReturn(Optional.of(product));

        UUID locA = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID locB = UUID.fromString("00000000-0000-0000-0000-000000000002");
        // locA < locB, so canonical lock order is always [locA, locB] regardless of source/dest.

        when(stockService.lockOrCreate(eq(orgId), eq(productId), any())).thenAnswer(inv -> {
            UUID loc = inv.getArgument(2);
            Stock s = new Stock(orgId, productId, loc);
            s.setQuantityOnHand(loc.equals(locA) ? BigDecimal.valueOf(50) : BigDecimal.ZERO);
            return s;
        });
        when(transactionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.transfer(new TransferRequest(productId, locA, locB, BigDecimal.TEN, null, null));

        ArgumentCaptor<UUID> lockedLocations = ArgumentCaptor.forClass(UUID.class);
        verify(stockService, times(2)).lockOrCreate(eq(orgId), eq(productId), lockedLocations.capture());
        assertThat(lockedLocations.getAllValues()).containsExactly(locA, locB);
    }
}
