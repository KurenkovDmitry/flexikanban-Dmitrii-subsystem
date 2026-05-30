package db

import (
	"testing"

	"go.mongodb.org/mongo-driver/bson"
)

func TestMongoCollectionSchemasExposeDescriptions(t *testing.T) {
	schemas := mongoCollectionSchemas()
	if len(schemas) != 6 {
		t.Fatalf("expected 6 collection schemas, got %d", len(schemas))
	}

	foundModerationState := false
	for _, schema := range schemas {
		root, ok := schema.validator["$jsonSchema"].(bson.M)
		if !ok {
			t.Fatalf("collection %s does not expose $jsonSchema", schema.name)
		}
		if root["description"] == "" {
			t.Fatalf("collection %s is missing schema description", schema.name)
		}
		if schema.name == "moderation_state" {
			foundModerationState = true
		}
	}

	if !foundModerationState {
		t.Fatal("moderation_state schema description not found")
	}
}
