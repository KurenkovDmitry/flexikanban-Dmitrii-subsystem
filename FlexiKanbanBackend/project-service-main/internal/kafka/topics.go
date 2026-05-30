package kafka

import (
	"context"
	"errors"
	"fmt"
	"time"

	ckafka "github.com/confluentinc/confluent-kafka-go/v2/kafka"
)

// EnsureTopics creates Kafka topics if they are missing. Existing topics are ignored.
func EnsureTopics(ctx context.Context, brokers string, topics ...string) error {
	return EnsureTopicsWithSpec(ctx, brokers, 1, 1, topics...)
}

// EnsureTopicsWithSpec creates Kafka topics with explicit partition/replication settings.
// Existing topics are ignored.
func EnsureTopicsWithSpec(ctx context.Context, brokers string, numPartitions int, replicationFactor int, topics ...string) error {
	if numPartitions < 1 {
		numPartitions = 1
	}
	if replicationFactor < 1 {
		replicationFactor = 1
	}

	unique := make(map[string]struct{}, len(topics))
	specs := make([]ckafka.TopicSpecification, 0, len(topics))
	for _, topic := range topics {
		if topic == "" {
			continue
		}
		if _, ok := unique[topic]; ok {
			continue
		}
		unique[topic] = struct{}{}
		specs = append(specs, ckafka.TopicSpecification{
			Topic:             topic,
			NumPartitions:     numPartitions,
			ReplicationFactor: replicationFactor,
			Config: map[string]string{
				"cleanup.policy":      "delete",
				"retention.ms":        "604800000",
				"segment.ms":          "3600000",
				"segment.bytes":       "268435456",
				"max.message.bytes":   "1048576",
				"min.insync.replicas": "1",
			},
		})
	}

	if len(specs) == 0 {
		return nil
	}

	admin, err := ckafka.NewAdminClient(&ckafka.ConfigMap{"bootstrap.servers": brokers})
	if err != nil {
		return fmt.Errorf("create admin client: %w", err)
	}
	defer admin.Close()

	adminCtx, cancel := context.WithTimeout(ctx, 10*time.Second)
	defer cancel()

	results, err := admin.CreateTopics(adminCtx, specs)
	if err != nil {
		return fmt.Errorf("create topics request failed: %w", err)
	}

	var joined error
	for _, res := range results {
		switch res.Error.Code() {
		case ckafka.ErrNoError, ckafka.ErrTopicAlreadyExists:
			continue
		default:
			joined = errors.Join(joined, fmt.Errorf("topic %s: %w", res.Topic, res.Error))
		}
	}
	return joined
}
