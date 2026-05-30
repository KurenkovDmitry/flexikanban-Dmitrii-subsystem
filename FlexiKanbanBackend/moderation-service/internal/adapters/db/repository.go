package db

import (
	"context"
	"errors"
	"fmt"
	"strconv"
	"strings"
	"time"

	"github.com/google/uuid"
	"go.mongodb.org/mongo-driver/bson"
	"go.mongodb.org/mongo-driver/mongo"
	"go.mongodb.org/mongo-driver/mongo/options"
	"go.mongodb.org/mongo-driver/mongo/readpref"

	"moderation-service/internal/domain"
)

type MongoRepository struct {
	client *mongo.Client
	db     *mongo.Database

	lexiconColl         *mongo.Collection
	imageHashesColl     *mongo.Collection
	termReportsColl     *mongo.Collection
	imageReportsColl    *mongo.Collection
	moderationStateColl *mongo.Collection
	metaColl            *mongo.Collection
}

func NewMongoRepository(ctx context.Context, uri string, database string) (*MongoRepository, error) {
	client, err := mongo.Connect(ctx, options.Client().ApplyURI(uri))
	if err != nil {
		return nil, err
	}
	if err := client.Ping(ctx, readpref.Primary()); err != nil {
		_ = client.Disconnect(context.Background())
		return nil, err
	}

	db := client.Database(database)
	return &MongoRepository{
		client:              client,
		db:                  db,
		lexiconColl:         db.Collection("lexicon_terms"),
		imageHashesColl:     db.Collection("image_hashes"),
		termReportsColl:     db.Collection("term_reports"),
		imageReportsColl:    db.Collection("image_reports"),
		moderationStateColl: db.Collection("moderation_state"),
		metaColl:            db.Collection("moderation_meta"),
	}, nil
}

func (r *MongoRepository) Close(ctx context.Context) error {
	return r.client.Disconnect(ctx)
}

func (r *MongoRepository) EnsureIndexes(ctx context.Context) error {
	if err := r.ensureCollectionSchemas(ctx); err != nil {
		return err
	}

	_, err := r.lexiconColl.Indexes().CreateOne(ctx, mongo.IndexModel{
		Keys:    bson.D{{Key: "normalized", Value: 1}},
		Options: options.Index().SetUnique(true),
	})
	if err != nil {
		return err
	}

	_, err = r.imageHashesColl.Indexes().CreateOne(ctx, mongo.IndexModel{
		Keys:    bson.D{{Key: "hash", Value: 1}},
		Options: options.Index().SetUnique(true),
	})
	if err != nil {
		return err
	}

	_, err = r.termReportsColl.Indexes().CreateOne(ctx, mongo.IndexModel{
		Keys:    bson.D{{Key: "term_normalized", Value: 1}, {Key: "user_id", Value: 1}},
		Options: options.Index().SetUnique(true),
	})
	if err != nil {
		return err
	}

	_, err = r.imageReportsColl.Indexes().CreateOne(ctx, mongo.IndexModel{
		Keys:    bson.D{{Key: "hash", Value: 1}, {Key: "user_id", Value: 1}},
		Options: options.Index().SetUnique(true),
	})
	if err != nil {
		return err
	}

	_, err = r.moderationStateColl.Indexes().CreateOne(ctx, mongo.IndexModel{
		Keys: bson.D{
			{Key: "source_service", Value: 1},
			{Key: "entity_type", Value: 1},
			{Key: "entity_id", Value: 1},
			{Key: "field_name", Value: 1},
		},
		Options: options.Index().SetUnique(true),
	})
	if err != nil {
		return err
	}

	_, err = r.metaColl.Indexes().CreateOne(ctx, mongo.IndexModel{
		Keys:    bson.D{{Key: "key", Value: 1}},
		Options: options.Index().SetUnique(true),
	})
	return err
}

func (r *MongoRepository) ensureCollectionSchemas(ctx context.Context) error {
	for _, spec := range mongoCollectionSchemas() {
		if err := r.ensureCollectionSchema(ctx, spec); err != nil {
			return fmt.Errorf("ensure schema for collection %s: %w", spec.name, err)
		}
	}
	return nil
}

func (r *MongoRepository) ensureCollectionSchema(ctx context.Context, spec mongoCollectionSchema) error {
	createOpts := options.CreateCollection().
		SetValidator(spec.validator).
		SetValidationAction("warn").
		SetValidationLevel("moderate")

	err := r.db.CreateCollection(ctx, spec.name, createOpts)
	if err == nil {
		return nil
	}

	var commandErr mongo.CommandError
	if !errors.As(err, &commandErr) {
		return err
	}
	if commandErr.Code != 48 && !strings.Contains(strings.ToLower(commandErr.Message), "already exists") {
		return err
	}

	return r.db.RunCommand(
		ctx,
		bson.D{
			{Key: "collMod", Value: spec.name},
			{Key: "validator", Value: spec.validator},
			{Key: "validationAction", Value: "warn"},
			{Key: "validationLevel", Value: "moderate"},
		},
	).Err()
}

func (r *MongoRepository) LoadLexicon(ctx context.Context) ([]domain.LexiconTerm, error) {
	cursor, err := r.lexiconColl.Find(ctx, bson.D{})
	if err != nil {
		return nil, err
	}
	defer cursor.Close(ctx)

	terms := make([]domain.LexiconTerm, 0)
	for cursor.Next(ctx) {
		var doc struct {
			Term       string `bson:"term"`
			Normalized string `bson:"normalized"`
			Severity   string `bson:"severity"`
			Source     string `bson:"source"`
		}
		if err := cursor.Decode(&doc); err != nil {
			return nil, err
		}
		terms = append(terms, domain.LexiconTerm{
			Term:       doc.Term,
			Normalized: doc.Normalized,
			Severity:   domain.Severity(strings.ToLower(doc.Severity)),
			Source:     doc.Source,
		})
	}
	if err := cursor.Err(); err != nil {
		return nil, err
	}
	return terms, nil
}

func (r *MongoRepository) LoadImageHashes(ctx context.Context) ([]domain.ImageHash, error) {
	cursor, err := r.imageHashesColl.Find(ctx, bson.D{})
	if err != nil {
		return nil, err
	}
	defer cursor.Close(ctx)

	items := make([]domain.ImageHash, 0)
	for cursor.Next(ctx) {
		var doc struct {
			Hash   string `bson:"hash"`
			Source string `bson:"source"`
		}
		if err := cursor.Decode(&doc); err != nil {
			return nil, err
		}
		items = append(items, domain.ImageHash{
			Hash:   doc.Hash,
			Source: doc.Source,
		})
	}
	if err := cursor.Err(); err != nil {
		return nil, err
	}
	return items, nil
}

func (r *MongoRepository) UpsertTerm(ctx context.Context, term domain.LexiconTerm) error {
	now := time.Now().UTC()
	_, err := r.lexiconColl.UpdateOne(
		ctx,
		bson.M{"normalized": term.Normalized},
		bson.M{
			"$set": bson.M{
				"term":       term.Term,
				"normalized": term.Normalized,
				"severity":   string(term.Severity),
				"source":     term.Source,
				"updated_at": now,
			},
			"$setOnInsert": bson.M{"created_at": now},
		},
		options.Update().SetUpsert(true),
	)
	return err
}

func (r *MongoRepository) DeleteTerm(ctx context.Context, normalized string) (bool, error) {
	result, err := r.lexiconColl.DeleteOne(ctx, bson.M{"normalized": normalized})
	if err != nil {
		return false, err
	}
	return result.DeletedCount > 0, nil
}

func (r *MongoRepository) RecordTermReport(ctx context.Context, normalized string, userID uuid.UUID) (int, error) {
	_, err := r.termReportsColl.InsertOne(ctx, bson.M{
		"term_normalized": normalized,
		"user_id":         userID.String(),
		"created_at":      time.Now().UTC(),
	})
	if err != nil && !mongo.IsDuplicateKeyError(err) {
		return 0, err
	}
	count, err := r.termReportsColl.CountDocuments(ctx, bson.M{"term_normalized": normalized})
	if err != nil {
		return 0, err
	}
	return int(count), nil
}

func (r *MongoRepository) UpsertImageHash(ctx context.Context, hash domain.ImageHash) error {
	now := time.Now().UTC()
	_, err := r.imageHashesColl.UpdateOne(
		ctx,
		bson.M{"hash": hash.Hash},
		bson.M{
			"$set": bson.M{
				"hash":       hash.Hash,
				"source":     hash.Source,
				"updated_at": now,
			},
			"$setOnInsert": bson.M{"created_at": now},
		},
		options.Update().SetUpsert(true),
	)
	return err
}

func (r *MongoRepository) DeleteImageHash(ctx context.Context, hash string) (bool, error) {
	result, err := r.imageHashesColl.DeleteOne(ctx, bson.M{"hash": hash})
	if err != nil {
		return false, err
	}
	return result.DeletedCount > 0, nil
}

func (r *MongoRepository) RecordImageReport(ctx context.Context, hash string, userID uuid.UUID) (int, error) {
	_, err := r.imageReportsColl.InsertOne(ctx, bson.M{
		"hash":       hash,
		"user_id":    userID.String(),
		"created_at": time.Now().UTC(),
	})
	if err != nil && !mongo.IsDuplicateKeyError(err) {
		return 0, err
	}
	count, err := r.imageReportsColl.CountDocuments(ctx, bson.M{"hash": hash})
	if err != nil {
		return 0, err
	}
	return int(count), nil
}

func (r *MongoRepository) CurrentPolicyVersion(ctx context.Context) (int64, error) {
	maxUpdatedAt := time.Time{}
	for _, coll := range []*mongo.Collection{r.lexiconColl, r.imageHashesColl} {
		var doc struct {
			UpdatedAt time.Time `bson:"updated_at"`
		}
		err := coll.FindOne(ctx, bson.D{}, options.FindOne().SetSort(bson.D{{Key: "updated_at", Value: -1}})).Decode(&doc)
		if errors.Is(err, mongo.ErrNoDocuments) {
			continue
		}
		if err != nil {
			return 0, err
		}
		if doc.UpdatedAt.After(maxUpdatedAt) {
			maxUpdatedAt = doc.UpdatedAt
		}
	}
	if maxUpdatedAt.IsZero() {
		return 0, nil
	}
	return maxUpdatedAt.Unix(), nil
}

func (r *MongoRepository) UpsertModerationState(ctx context.Context, state domain.ModerationState) error {
	now := time.Now().UTC()
	_, err := r.moderationStateColl.UpdateOne(
		ctx,
		bson.M{
			"source_service": state.SourceService,
			"entity_type":    state.EntityType,
			"entity_id":      state.EntityID,
			"field_name":     state.FieldName,
		},
		bson.M{
			"$set": bson.M{
				"source_service":  state.SourceService,
				"entity_type":     state.EntityType,
				"entity_id":       state.EntityID,
				"field_name":      state.FieldName,
				"payload_type":    state.PayloadType,
				"raw_text":        state.RawText,
				"moderated_text":  state.ModeratedText,
				"clean":           state.Clean,
				"warnings":        state.Warnings,
				"image_hash":      state.ImageHash,
				"image_status":    state.ImageStatus,
				"needs_blur":      state.NeedsBlur,
				"metadata":        state.Metadata,
				"lexicon_version": state.LexiconVer,
				"updated_at":      now,
			},
			"$setOnInsert": bson.M{"created_at": now},
		},
		options.Update().SetUpsert(true),
	)
	return err
}

func (r *MongoRepository) ListModerationStates(ctx context.Context) ([]domain.ModerationState, error) {
	cursor, err := r.moderationStateColl.Find(ctx, bson.D{})
	if err != nil {
		return nil, err
	}
	defer cursor.Close(ctx)

	states := make([]domain.ModerationState, 0)
	for cursor.Next(ctx) {
		var doc struct {
			SourceService string            `bson:"source_service"`
			EntityType    string            `bson:"entity_type"`
			EntityID      string            `bson:"entity_id"`
			FieldName     string            `bson:"field_name"`
			PayloadType   string            `bson:"payload_type"`
			RawText       string            `bson:"raw_text"`
			ModeratedText string            `bson:"moderated_text"`
			Clean         bool              `bson:"clean"`
			Warnings      []string          `bson:"warnings"`
			ImageHash     string            `bson:"image_hash"`
			ImageStatus   string            `bson:"image_status"`
			NeedsBlur     bool              `bson:"needs_blur"`
			Metadata      map[string]string `bson:"metadata"`
			LexiconVer    int64             `bson:"lexicon_version"`
			UpdatedAt     time.Time         `bson:"updated_at"`
		}
		if err := cursor.Decode(&doc); err != nil {
			return nil, err
		}
		states = append(states, domain.ModerationState{
			SourceService: doc.SourceService,
			EntityType:    doc.EntityType,
			EntityID:      doc.EntityID,
			FieldName:     doc.FieldName,
			PayloadType:   doc.PayloadType,
			RawText:       doc.RawText,
			ModeratedText: doc.ModeratedText,
			Clean:         doc.Clean,
			Warnings:      doc.Warnings,
			ImageHash:     doc.ImageHash,
			ImageStatus:   doc.ImageStatus,
			NeedsBlur:     doc.NeedsBlur,
			Metadata:      doc.Metadata,
			LexiconVer:    doc.LexiconVer,
			UpdatedAt:     doc.UpdatedAt,
		})
	}
	if err := cursor.Err(); err != nil {
		return nil, err
	}
	return states, nil
}

func (r *MongoRepository) GetMeta(ctx context.Context, key string) (string, error) {
	var doc struct {
		Value string `bson:"value"`
	}
	err := r.metaColl.FindOne(ctx, bson.M{"key": key}).Decode(&doc)
	if errors.Is(err, mongo.ErrNoDocuments) {
		return "", nil
	}
	if err != nil {
		return "", err
	}
	return doc.Value, nil
}

func (r *MongoRepository) SetMeta(ctx context.Context, key string, value string) error {
	_, err := r.metaColl.UpdateOne(
		ctx,
		bson.M{"key": key},
		bson.M{
			"$set": bson.M{
				"key":        key,
				"value":      value,
				"updated_at": time.Now().UTC(),
			},
		},
		options.Update().SetUpsert(true),
	)
	return err
}

func (r *MongoRepository) TryMarkEODVersion(ctx context.Context, version int64) (bool, error) {
	value := strconv.FormatInt(version, 10)

	var prev struct {
		Value string `bson:"value"`
	}
	err := r.metaColl.FindOneAndUpdate(
		ctx,
		bson.M{"key": "last_eod_policy_version"},
		bson.M{
			"$set": bson.M{
				"key":        "last_eod_policy_version",
				"value":      value,
				"updated_at": time.Now().UTC(),
			},
		},
		options.FindOneAndUpdate().SetUpsert(true).SetReturnDocument(options.Before),
	).Decode(&prev)
	if errors.Is(err, mongo.ErrNoDocuments) {
		return true, nil
	}
	if err != nil {
		return false, err
	}
	if prev.Value == value {
		return false, nil
	}
	return true, nil
}

type mongoCollectionSchema struct {
	name      string
	validator bson.M
}

func mongoCollectionSchemas() []mongoCollectionSchema {
	return []mongoCollectionSchema{
		{
			name: "lexicon_terms",
			validator: rootSchema(
				"Dictionary of banned or risky text terms used by moderation-service text checks.",
				[]string{"term", "normalized", "severity", "source"},
				bson.M{
					"term":       schemaField("string", "Original lexicon term as entered by moderators or imported sources."),
					"normalized": schemaField("string", "Normalized term used for case-insensitive matching and unique lookup."),
					"severity":   schemaField("string", "Severity level applied when the term is detected in user content."),
					"source":     schemaField("string", "Origin of the lexicon entry, for example seed data or user reports."),
					"created_at": schemaField("date", "Timestamp when the term entry was first created."),
					"updated_at": schemaField("date", "Timestamp of the latest term entry update."),
				},
			),
		},
		{
			name: "image_hashes",
			validator: rootSchema(
				"Dictionary of blocked or known image hashes used by image moderation.",
				[]string{"hash", "source"},
				bson.M{
					"hash":       schemaField("string", "Normalized perceptual or content hash used for image matching."),
					"source":     schemaField("string", "Origin of the image hash entry."),
					"created_at": schemaField("date", "Timestamp when the image hash entry was created."),
					"updated_at": schemaField("date", "Timestamp of the latest image hash update."),
				},
			),
		},
		{
			name: "term_reports",
			validator: rootSchema(
				"User-submitted reports for suspicious lexicon terms that may need moderator review.",
				[]string{"term_normalized", "user_id", "created_at"},
				bson.M{
					"term_normalized": schemaField("string", "Normalized reported term that the user flagged."),
					"user_id":         schemaField("string", "Application user who submitted the term report."),
					"created_at":      schemaField("date", "Timestamp when the term report was recorded."),
				},
			),
		},
		{
			name: "image_reports",
			validator: rootSchema(
				"User-submitted reports for suspicious images keyed by the detected image hash.",
				[]string{"hash", "user_id", "created_at"},
				bson.M{
					"hash":       schemaField("string", "Reported image hash that should be reviewed by moderators."),
					"user_id":    schemaField("string", "Application user who submitted the image report."),
					"created_at": schemaField("date", "Timestamp when the image report was recorded."),
				},
			),
		},
		{
			name: "moderation_state",
			validator: rootSchema(
				"Latest moderation result for a concrete source entity field, reused by sync and EOD jobs.",
				[]string{"source_service", "entity_type", "entity_id", "field_name", "payload_type", "clean"},
				bson.M{
					"source_service":  schemaField("string", "Backend service that owns the moderated entity."),
					"entity_type":     schemaField("string", "Type of moderated entity, for example task, message, or comment."),
					"entity_id":       schemaField("string", "Identifier of the moderated entity instance."),
					"field_name":      schemaField("string", "Concrete field of the entity that was moderated."),
					"payload_type":    schemaField("string", "Moderated payload kind, for example text or image."),
					"raw_text":        schemaField("string", "Original text received from the source service before moderation."),
					"moderated_text":  schemaField("string", "Sanitized text returned after moderation rules were applied."),
					"clean":           schemaField("bool", "Whether the source text was considered clean without policy violations."),
					"warnings":        arraySchemaField("string", "List of moderation warnings detected for the text."),
					"image_hash":      schemaField("string", "Original normalized image hash used for image moderation and EOD rechecks."),
					"image_status":    schemaField("string", "Latest image moderation status returned by the moderation engine."),
					"needs_blur":      schemaField("bool", "Whether clients should blur the original image in safe mode."),
					"metadata":        objectSchemaField("Additional source metadata attached to the moderation result."),
					"lexicon_version": schemaField("long", "Lexicon version used when the moderation result was produced."),
					"created_at":      schemaField("date", "Timestamp when the moderation state row was first created."),
					"updated_at":      schemaField("date", "Timestamp of the latest moderation state update."),
				},
			),
		},
		{
			name: "moderation_meta",
			validator: rootSchema(
				"Service-level metadata values used by scheduled moderation jobs and version tracking.",
				[]string{"key", "value", "updated_at"},
				bson.M{
					"key":        schemaField("string", "Metadata key, for example last processed lexicon version."),
					"value":      schemaField("string", "Metadata value stored as a string."),
					"updated_at": schemaField("date", "Timestamp of the latest metadata update."),
				},
			),
		},
	}
}

func rootSchema(description string, required []string, properties bson.M) bson.M {
	requiredFields := make(bson.A, 0, len(required))
	for _, field := range required {
		requiredFields = append(requiredFields, field)
	}
	return bson.M{
		"$jsonSchema": bson.M{
			"bsonType":    "object",
			"description": description,
			"required":    requiredFields,
			"properties":  properties,
		},
	}
}

func schemaField(bsonType string, description string) bson.M {
	return bson.M{
		"bsonType":    bsonType,
		"description": description,
	}
}

func arraySchemaField(itemType string, description string) bson.M {
	return bson.M{
		"bsonType":    "array",
		"description": description,
		"items": bson.M{
			"bsonType": itemType,
		},
	}
}

func objectSchemaField(description string) bson.M {
	return bson.M{
		"bsonType":    "object",
		"description": description,
	}
}
