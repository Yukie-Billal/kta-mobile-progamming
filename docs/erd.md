# Entity Relationship Diagram (ERD) — Bank Sampah Bersinar

Diagram berikut menggambarkan skema final PostgreSQL (Supabase) setelah migrasi hardening, RLS, dan RPC.

```mermaid
erDiagram
    AUTH_USERS ||--|| PROFILES : "1:1 id (CASCADE)"
    RW_UNITS ||--o{ PROFILES : "rw_unit_id"
    PROFILES ||--o{ RW_UNITS : "assigned_courier_id"

    PROFILES ||--o{ PICKUP_REQUESTS : "warga_id"
    PROFILES ||--o{ PICKUP_REQUESTS : "petugas_id"
    PICKUP_REQUESTS ||--o{ PICKUP_ITEMS : "pickup_id (CASCADE)"
    WASTE_CATEGORIES ||--o{ PICKUP_ITEMS : "waste_category_id"

    PROFILES ||--o{ SAVINGS_LEDGER : "warga_id"
    PICKUP_REQUESTS ||--o| SAVINGS_LEDGER : "pickup_id (unique credit)"
    PROFILES ||--o{ SAVINGS_LEDGER : "created_by"

    PROFILES ||--o{ WITHDRAWAL_REQUESTS : "warga_id"
    PROFILES ||--o{ WITHDRAWAL_REQUESTS : "decided_by"
    SAVINGS_LEDGER ||--o| WITHDRAWAL_REQUESTS : "ledger_id"

    WASTE_CATEGORIES ||--o{ WAREHOUSE_INVENTORY_LOGS : "waste_category_id"
    PICKUP_REQUESTS ||--o{ WAREHOUSE_INVENTORY_LOGS : "pickup_id"
    PROFILES ||--o{ WAREHOUSE_INVENTORY_LOGS : "recorded_by"

    WASTE_CATEGORIES ||--o{ FACTORY_SHIPMENTS : "waste_category_id"
    PROFILES ||--o{ FACTORY_SHIPMENTS : "shipped_by"

    PROFILES ||--o{ WASTE_CATEGORIES : "updated_by"
    PROFILES ||--o{ AUDIT_LOGS : "actor_id"

    AUTH_USERS {
        uuid id PK
        text email
        jsonb raw_user_meta_data
    }

    RW_UNITS {
        uuid id PK
        text code UK
        text name
        text kelurahan
        text kecamatan
        text city
        uuid assigned_courier_id FK
        text assigned_courier_name
        boolean is_active
    }

    PROFILES {
        uuid id PK,FK
        text full_name
        text phone_number UK
        text role
        uuid rw_unit_id FK
        text address
        numeric current_balance
        numeric total_waste_kg
        timestamptz created_at
        timestamptz updated_at
    }

    WASTE_CATEGORIES {
        uuid id PK
        text code UK
        text name
        text category_group
        numeric price_per_kg
        numeric factory_price_per_kg
        text unit
        numeric current_stock_kg
        numeric max_capacity_kg
        boolean is_active
        uuid updated_by FK
    }

    PICKUP_REQUESTS {
        uuid id PK
        uuid warga_id FK
        uuid petugas_id FK
        timestamptz scheduled_at
        text time_slot
        text pickup_address
        text notes
        text status
        numeric total_estimated_weight_kg
        numeric total_actual_weight_kg
        numeric total_earned_rp
        timestamptz created_at
        timestamptz completed_at
    }

    PICKUP_ITEMS {
        uuid id PK
        uuid pickup_id FK
        uuid waste_category_id FK
        numeric estimated_weight_kg
        numeric actual_weight_kg
        numeric locked_price_per_kg
        numeric subtotal_rp "GENERATED"
    }

    SAVINGS_LEDGER {
        uuid id PK
        uuid warga_id FK
        uuid pickup_id FK
        text tx_type
        numeric amount_rp
        numeric balance_before_rp
        numeric balance_after_rp
        text description
        uuid created_by FK
        timestamptz created_at
    }

    WITHDRAWAL_REQUESTS {
        uuid id PK
        uuid warga_id FK
        numeric amount_rp
        text destination
        text status
        uuid ledger_id FK
        uuid decided_by FK
        timestamptz decided_at
        text rejection_reason
        timestamptz created_at
    }

    WAREHOUSE_INVENTORY_LOGS {
        uuid id PK
        uuid waste_category_id FK
        uuid pickup_id FK
        text tx_type
        numeric weight_change_kg
        numeric stock_after_kg
        text notes
        uuid recorded_by FK
        timestamptz created_at
    }

    FACTORY_SHIPMENTS {
        uuid id PK
        uuid waste_category_id FK
        numeric weight_kg
        numeric unit_price_rp
        numeric total_revenue_rp "GENERATED"
        text destination
        text notes
        uuid shipped_by FK
        timestamptz shipped_at
    }

    AUDIT_LOGS {
        uuid id PK
        uuid actor_id FK
        text actor_name
        text actor_role
        text action
        text entity_type
        text entity_id
        text details
        text status
        timestamptz created_at
    }
```
