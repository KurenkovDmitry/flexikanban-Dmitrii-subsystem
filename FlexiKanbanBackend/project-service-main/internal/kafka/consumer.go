package kafka

import (
	"context"
	"fmt"
	"reflect"

	"github.com/confluentinc/confluent-kafka-go/v2/kafka"
	"google.golang.org/protobuf/proto"
)

type Consumer[T proto.Message] struct {
	consumer *kafka.Consumer
	topics   []string
}

func NewConsumer[T proto.Message](brokers, groupID string, topics ...string) (*Consumer[T], error) {
	if len(topics) == 0 {
		return nil, fmt.Errorf("at least one topic must be provided")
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
		return nil, fmt.Errorf("failed to create consumer: %w", err)
	}

	err = c.SubscribeTopics(topics, nil)
	if err != nil {
		c.Close()
		return nil, fmt.Errorf("failed to subscribe: %w", err)
	}

	return &Consumer[T]{
		consumer: c,
		topics:   topics,
	}, nil
}

// Consume reads and deserializes messages until context is done
func (c *Consumer[T]) Consume(ctx context.Context, handler func(context.Context, T) error) error {
	return c.consumeInternal(ctx, func(ctx context.Context, _ []byte, msg T) error {
		return handler(ctx, msg)
	})
}

func (c *Consumer[T]) ConsumeWithKey(ctx context.Context, handler func(context.Context, []byte, T) error) error {
	return c.consumeInternal(ctx, handler)
}

func (c *Consumer[T]) consumeInternal(ctx context.Context, handler func(context.Context, []byte, T) error) error {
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
				msg := reflect.New(reflect.TypeOf(*new(T)).Elem()).Interface().(T)
				if err := DeserializeProto(e.Value, msg); err != nil {
					fmt.Printf("Deserialize error: %v\n", err)
					if _, commitErr := c.consumer.CommitMessage(e); commitErr != nil {
						fmt.Printf("Commit error after deserialization failure: %v\n", commitErr)
					}
					continue
				}
				if err := handler(ctx, e.Key, msg); err != nil {
					fmt.Printf("Handler error: %v\n", err)
					continue
				}
				if _, commitErr := c.consumer.CommitMessage(e); commitErr != nil {
					fmt.Printf("Commit error: %v\n", commitErr)
				}

			case kafka.Error:
				fmt.Printf("Consumer error: %v\n", e)
				if e.Code() == kafka.ErrUnknownPartition || e.Code() == kafka.ErrUnknownTopic {
					return e
				}
			}
		}
	}
}

func (c *Consumer[T]) Close() {
	c.consumer.Close()
}
