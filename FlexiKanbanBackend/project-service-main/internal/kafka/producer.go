package kafka

import (
	"context"
	"fmt"
	"sync"
	"time"

	"github.com/confluentinc/confluent-kafka-go/v2/kafka"
	"google.golang.org/protobuf/proto"
)

const (
	defaultAsyncProducerWorkers       = 2
	defaultAsyncProducerQueueCapacity = 256
)

type produceJob[T proto.Message] struct {
	ctx      context.Context
	msg      T
	onResult func(error)
}

type Producer[T proto.Message] struct {
	producer *kafka.Producer
	topic    string
	jobs     chan produceJob[T]
	wg       sync.WaitGroup
	mu       sync.RWMutex
	closed   bool
}

func NewProducer[T proto.Message](brokers, topic string) (*Producer[T], error) {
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
		return nil, fmt.Errorf("failed to create producer: %w", err)
	}

	producer := &Producer[T]{
		producer: p,
		topic:    topic,
		jobs:     make(chan produceJob[T], defaultAsyncProducerQueueCapacity),
	}
	producer.startWorkers(defaultAsyncProducerWorkers)
	return producer, nil
}

func (p *Producer[T]) Produce(ctx context.Context, msg T) error {
	data, err := SerializeProto(msg)
	if err != nil {
		return fmt.Errorf("serialize proto: %w", err)
	}

	deliveryChan := make(chan kafka.Event, 1)
	defer close(deliveryChan)

	err = p.producer.Produce(&kafka.Message{
		TopicPartition: kafka.TopicPartition{
			Topic:     &p.topic,
			Partition: kafka.PartitionAny,
		},
		Value: data,
	}, deliveryChan)
	if err != nil {
		return fmt.Errorf("produce message: %w", err)
	}

	select {
	case e := <-deliveryChan:
		m := e.(*kafka.Message)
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

func (p *Producer[T]) ProduceAsync(ctx context.Context, msg T, onResult func(error)) error {
	if p == nil || p.producer == nil {
		return fmt.Errorf("producer is not configured")
	}

	p.mu.RLock()
	if p.closed {
		p.mu.RUnlock()
		return fmt.Errorf("producer is closed")
	}
	job := produceJob[T]{
		ctx:      ctx,
		msg:      msg,
		onResult: onResult,
	}

	select {
	case <-ctx.Done():
		p.mu.RUnlock()
		return ctx.Err()
	case p.jobs <- job:
		p.mu.RUnlock()
		return nil
	}
}

func (p *Producer[T]) startWorkers(workers int) {
	if workers <= 0 {
		workers = 1
	}

	for range workers {
		p.wg.Add(1)
		go func() {
			defer p.wg.Done()
			for job := range p.jobs {
				err := p.Produce(job.ctx, job.msg)
				if job.onResult != nil {
					job.onResult(err)
				}
			}
		}()
	}
}

func (p *Producer[T]) Close() {
	if p == nil {
		return
	}

	p.mu.Lock()
	if p.closed {
		p.mu.Unlock()
		return
	}
	p.closed = true
	close(p.jobs)
	p.mu.Unlock()

	p.wg.Wait()
	p.producer.Close()
}
