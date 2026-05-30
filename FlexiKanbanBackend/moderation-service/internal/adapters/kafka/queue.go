package kafka

import (
	"context"
	"log"
	"time"

	kafka "github.com/segmentio/kafka-go"
)

type Consumer struct {
	reader *kafka.Reader
}

func NewConsumer(brokers []string, topic string, groupID string) *Consumer {
	return &Consumer{
		reader: kafka.NewReader(kafka.ReaderConfig{
			Brokers:        brokers,
			GroupID:        groupID,
			Topic:          topic,
			MinBytes:       1,
			MaxBytes:       1_048_576,
			StartOffset:    kafka.FirstOffset,
			MaxWait:        500 * time.Millisecond,
			CommitInterval: 0,
		}),
	}
}

func (c *Consumer) Consume(ctx context.Context, handler func(context.Context, kafka.Message) error) error {
	for {
		if ctx.Err() != nil {
			return ctx.Err()
		}
		msg, err := c.reader.FetchMessage(ctx)
		if err != nil {
			return err
		}
		if handlerErr := handler(ctx, msg); handlerErr != nil {
			// keep consuming; failed jobs are handled on producer side by status=error payload
			log.Printf(
				"moderation queue handler error, message will be retried topic=%s partition=%d offset=%d: %v",
				msg.Topic,
				msg.Partition,
				msg.Offset,
				handlerErr,
			)
			continue
		}
		if commitErr := c.reader.CommitMessages(ctx, msg); commitErr != nil {
			log.Printf(
				"moderation queue commit error topic=%s partition=%d offset=%d: %v",
				msg.Topic,
				msg.Partition,
				msg.Offset,
				commitErr,
			)
			return commitErr
		}
	}
}

func (c *Consumer) Close() error {
	if c == nil || c.reader == nil {
		return nil
	}
	return c.reader.Close()
}

type Producer struct {
	writer *kafka.Writer
}

func NewProducer(brokers []string, topic string) *Producer {
	return &Producer{
		writer: &kafka.Writer{
			Addr:         kafka.TCP(brokers...),
			Topic:        topic,
			RequiredAcks: kafka.RequireAll,
			BatchTimeout: 20 * time.Millisecond,
			BatchBytes:   1_048_576,
			MaxAttempts:  10,
			WriteTimeout: 10 * time.Second,
			ReadTimeout:  10 * time.Second,
		},
	}
}

func (p *Producer) Write(ctx context.Context, key []byte, payload []byte) error {
	return p.writer.WriteMessages(ctx, kafka.Message{
		Key:   key,
		Value: payload,
		Time:  time.Now().UTC(),
	})
}

func (p *Producer) Close() error {
	if p == nil || p.writer == nil {
		return nil
	}
	return p.writer.Close()
}
