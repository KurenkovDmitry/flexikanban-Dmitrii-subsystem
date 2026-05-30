package moderation

import (
	"context"
	"fmt"
	"strings"
	"time"

	"github.com/google/uuid"
	"project-service-main/internal/kafka"
)

type Publisher interface {
	Publish(ctx context.Context, job Job) error
}

type KafkaPublisher struct {
	producer      *kafka.JSONProducer
	sourceService string
}

func NewKafkaPublisher(producer *kafka.JSONProducer, sourceService string) *KafkaPublisher {
	return &KafkaPublisher{
		producer:      producer,
		sourceService: strings.TrimSpace(sourceService),
	}
}

func (p *KafkaPublisher) Publish(ctx context.Context, job Job) error {
	if p == nil || p.producer == nil {
		return nil
	}
	if strings.TrimSpace(job.EventID) == "" {
		job.EventID = uuid.NewString()
	}
	if strings.TrimSpace(job.SourceService) == "" {
		job.SourceService = p.sourceService
	}
	if strings.TrimSpace(job.SourceService) == "" {
		job.SourceService = "project-service"
	}
	if job.RequestedAt.IsZero() {
		job.RequestedAt = time.Now().UTC()
	}
	key := fmt.Sprintf("%s:%s:%s", job.SourceService, job.EntityType, job.EntityID)
	return p.producer.Produce(ctx, key, job)
}
