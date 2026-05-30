package kafka

import (
	"context"
	"fmt"
	"time"

	ckafka "github.com/confluentinc/confluent-kafka-go/v2/kafka"
	"github.com/confluentinc/confluent-kafka-go/v2/schemaregistry"
	"github.com/confluentinc/confluent-kafka-go/v2/schemaregistry/serde"
	"github.com/confluentinc/confluent-kafka-go/v2/schemaregistry/serde/protobuf"
	"project-service-main/internal/kafka/emailpb"
)

type EmailSender struct {
	producer   *ckafka.Producer
	serializer *protobuf.Serializer
	topic      string
}

func NewEmailSender(brokers, schemaRegistryURL, topic string) (*EmailSender, error) {
	if brokers == "" || schemaRegistryURL == "" || topic == "" {
		return nil, fmt.Errorf("email sender config is incomplete")
	}
	producer, err := ckafka.NewProducer(&ckafka.ConfigMap{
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
		return nil, fmt.Errorf("create producer: %w", err)
	}

	srClient, err := schemaregistry.NewClient(schemaregistry.NewConfig(schemaRegistryURL))
	if err != nil {
		producer.Close()
		return nil, fmt.Errorf("create schema registry client: %w", err)
	}

	serializer, err := protobuf.NewSerializer(srClient, serde.ValueSerde, protobuf.NewSerializerConfig())
	if err != nil {
		producer.Close()
		return nil, fmt.Errorf("create protobuf serializer: %w", err)
	}

	return &EmailSender{
		producer:   producer,
		serializer: serializer,
		topic:      topic,
	}, nil
}

func (s *EmailSender) Send(ctx context.Context, to, subject, body string) error {
	if s == nil || s.producer == nil || s.serializer == nil {
		return fmt.Errorf("email sender not configured")
	}
	payload, err := s.serializer.Serialize(s.topic, &emailpb.EmailPayload2{
		To:      to,
		Subject: subject,
		Body:    body,
	})
	if err != nil {
		return fmt.Errorf("serialize email payload: %w", err)
	}

	deliveryChan := make(chan ckafka.Event, 1)
	defer close(deliveryChan)

	err = s.producer.Produce(&ckafka.Message{
		TopicPartition: ckafka.TopicPartition{
			Topic:     &s.topic,
			Partition: ckafka.PartitionAny,
		},
		Value: payload,
	}, deliveryChan)
	if err != nil {
		return fmt.Errorf("produce email message: %w", err)
	}

	select {
	case e := <-deliveryChan:
		m := e.(*ckafka.Message)
		if m.TopicPartition.Error != nil {
			return fmt.Errorf("delivery failed: %w", m.TopicPartition.Error)
		}
	case <-ctx.Done():
		return ctx.Err()
	case <-time.After(10 * time.Second):
		return fmt.Errorf("delivery timeout")
	}

	return nil
}

func (s *EmailSender) Close() {
	if s == nil {
		return
	}
	if s.producer != nil {
		s.producer.Close()
	}
}
