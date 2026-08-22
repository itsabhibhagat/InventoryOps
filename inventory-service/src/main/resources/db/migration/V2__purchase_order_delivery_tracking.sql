-- Fills a gap against the architecture doc's exception-dashboard rules (Section 2B/21): "PO
-- delayed" was listed as a rule but nothing tracked an expected delivery date, whether a PO was
-- actually late, or why. This adds the columns; the "who sees it" side is a pull-based
-- GET /purchase-orders/overdue endpoint (see PurchaseOrderService/Controller) rather than a
-- background push alert — see INVENTORY_SERVICE_GUIDE.md for why a cross-tenant scheduled sweep
-- isn't safe to build the same way the outbox relay is (Inventory Service doesn't own the list of
-- organizations, and purchase_order is real tenant business data under RLS, unlike outbox_event).

SET search_path TO inventory;

ALTER TABLE purchase_order
    ADD COLUMN expected_delivery_date DATE,
    ADD COLUMN delay_reason           TEXT,
    ADD COLUMN delay_reason_set_at    TIMESTAMPTZ,
    ADD COLUMN delay_reason_set_by    UUID;

-- Serves "which of my org's POs are overdue right now" cheaply — only rows that could possibly be
-- overdue (still awaiting delivery, and have a date to compare against) are indexed.
CREATE INDEX idx_po_overdue ON purchase_order (organization_id, expected_delivery_date)
    WHERE status IN ('SUBMITTED', 'PARTIALLY_RECEIVED') AND expected_delivery_date IS NOT NULL;
