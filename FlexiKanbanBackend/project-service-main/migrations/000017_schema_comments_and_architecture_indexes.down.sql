DROP INDEX IF EXISTS architecture_entry_layer_created_idx;
DROP INDEX IF EXISTS architecture_entry_source_lookup_idx;

-- COMMENT ON metadata is intentionally preserved on rollback because it does not affect runtime behavior.
