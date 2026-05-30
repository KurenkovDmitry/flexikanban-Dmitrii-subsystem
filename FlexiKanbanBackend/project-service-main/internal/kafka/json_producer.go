package kafka

import (
	"context"
	"encoding/json"
	"fmt"
	"time"

	"github.com/confluentinc/confluent-kafka-go/v2/kafka"
)

type JSONProducer struct {
	producer *kafka.Producer
	topic    string
}

func NewJSONProducer(brokers, topic string) (*JSONProducer, error) {
	p, err := kafka.NewProducer(&kafka.ConfigMap{
		"bootstrap.servers":                     brokers,
		"acks":                                  "all",
		"enable.idempotence":                    true,
		"max.in.flight.requests.per.connection": 5,
		"retries":                               1000000,
		"retry.backoff.ms":                      500,
		"message.timeout.ms":                    120000,
		"request.timeout.ms":                    30000,
		"compression.type":                      "lz4",
		"batch.size":                            32768,
		"linger.ms":                             5,
		"message.max.bytes":                     1048576,
		"queue.buffering.max.kbytes":            2048,
	})
	if err != nil {
		return nil, fmt.Errorf("create json producer: %w", err)
	}
	return &JSONProducer{producer: p, topic: topic}, nil
}

func (p *JSONProducer) Produce(ctx context.Context, key string, payload any) error {
	body, err := json.Marshal(payload)
	if err != nil {
		return fmt.Errorf("marshal json payload: %w", err)
	}

	delivery := make(chan kafka.Event, 1)
	defer close(delivery)
	if err := p.producer.Produce(&kafka.Message{
		TopicPartition: kafka.TopicPartition{
			Topic:     &p.topic,
			Partition: kafka.PartitionAny,
		},
		Key:   []byte(key),
		Value: body,
	}, delivery); err != nil {
		return fmt.Errorf("produce json message: %w", err)
	}

	select {
	case ev := <-delivery:
		msg, ok := ev.(*kafka.Message)
		if !ok {
			return fmt.Errorf("unexpected delivery event")
		}
		if msg.TopicPartition.Error != nil {
			return fmt.Errorf("json delivery failed: %w", msg.TopicPartition.Error)
		}
	case <-ctx.Done():
		return ctx.Err()
	case <-time.After(10 * time.Second):
		return fmt.Errorf("json delivery timeout")
	}
	return nil
}

func (p *JSONProducer) Close() {
	if p == nil || p.producer == nil {
		return
	}
	p.producer.Close()
}
