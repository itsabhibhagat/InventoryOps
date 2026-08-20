CREATE TABLE documents (
    id              BIGSERIAL PRIMARY KEY,
    employee_id     BIGINT NOT NULL REFERENCES employees(id) ON DELETE CASCADE,
    document_name   VARCHAR(255) NOT NULL,
    document_type   VARCHAR(50),
    storage_ref     VARCHAR(500) NOT NULL,
    uploaded_at     TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_documents_employee ON documents(employee_id);
