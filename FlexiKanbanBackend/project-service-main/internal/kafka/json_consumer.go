package kafka

import (
	"context"
	"fmt"

	"github.com/confluentinc/confluent-kafka-go/v2/kafka"
)

type JSONConsumer struct {
	consumer *kafka.Consumer
}

func NewJSONConsumer(brokers, groupID string, topics ...string) (*JSONConsumer, error) {
	if len(topics) == 0 {
		return nil, fmt.Errorf("at least one json topic must be provided")
	}
	c, err := kafka.NewConsumer(&kafka.ConfigMap{
		"bootstrap.servers":         brokers,
		"group.id":                  groupID,
		"auto.offset.reset":         "earliest",
		"enable.auto.commit":        false,
		"isolation.level":           "read_committed",
		"max.poll.interval.ms":      300000,
		"session.timeout.ms":        10000,
		"heartbeat.interval.ms":     3000,
		"fetch.wait.max.ms":         500,
		"max.partition.fetch.bytes": 1048576,
	})
	if err != nil {
		return nil, fmt.Errorf("create json consumer: %w", err)
	}
	if err := c.SubscribeTopics(topics, nil); err != nil {
		c.Close()
		return nil, fmt.Errorf("subscribe json consumer: %w", err)
	}
	return &JSONConsumer{consumer: c}, nil
}

func (c *JSONConsumer) Consume(ctx context.Context, handler func(context.Context, []byte, []byte) error) error {
	for {
		select {
		case <-ctx.Done():
			return ctx.Err()
		default:
			ev := c.consumer.Poll(100)
			if ev == nil {
				continue
			}
			switch e := ev.(type) {
			case *kafka.Message:
				if err := handler(ctx, e.Key, e.Value); err != nil {
					fmt.Printf("JSON handler error: %v\n", err)
					continue
				}
				if _, commitErr := c.consumer.CommitMessage(e); commitErr != nil {
					fmt.Printf("JSON commit error: %v\n", commitErr)
				}
			case kafka.Error:
				fmt.Printf("JSON consumer error: %v\n", e)
				if e.Code() == kafka.ErrUnknownPartition || e.Code() == kafka.ErrUnknownTopic {
					return e
				}
			}
		}
	}
}

func (c *JSONConsumer) Close() {
	if c == nil || c.consumer == nil {
		return
	}
	c.consumer.Close()
}
