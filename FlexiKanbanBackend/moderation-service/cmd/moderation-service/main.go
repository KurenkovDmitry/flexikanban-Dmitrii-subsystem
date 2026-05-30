package main

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"log"
	"net/http"
	"os"
	"os/signal"
	"strings"
	"syscall"
	"time"

	kafkago "github.com/segmentio/kafka-go"

	"moderation-service/internal/adapters/db"
	httpadapter "moderation-service/internal/adapters/http"
	kafkaadapter "moderation-service/internal/adapters/kafka"
	"moderation-service/internal/app"
	"moderation-service/internal/domain"
	"moderation-service/internal/infra"
)

func main() {
	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	cfg, err := infra.LoadConfig()
	if err != nil {
		log.Fatalf("config error: %v", err)
	}

	repo, err := db.NewMongoRepository(ctx, cfg.MongoURI, cfg.MongoDatabase)
	if err != nil {
		log.Fatalf("mongo init: %v", err)
	}
	defer func() {
		closeCtx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
		defer cancel()
		if err := repo.Close(closeCtx); err != nil {
			log.Printf("mongo close: %v", err)
		}
	}()

	if err := repo.EnsureIndexes(ctx); err != nil {
		log.Fatalf("mongo indexes: %v", err)
	}
	service, err := app.NewModerationService(ctx, repo, app.ModerationConfig{
		AutoBanThreshold:             cfg.AutoBanThreshold,
		HardSimilarityThreshold:      cfg.HardSimilarityThreshold,
		WarnSimilarityThreshold:      cfg.WarnSimilarityThreshold,
		HardDeviationThreshold:       cfg.HardDeviationThreshold,
		HardMaskedDeviationThreshold: cfg.HardMaskedDeviationThreshold,
		ImageBlockDistance:           cfg.ImageBlockDistance,
		ImageWarnDistance:            cfg.ImageWarnDistance,
	})
	if err != nil {
		log.Fatalf("moderation init error: %v", err)
	}
	if err := service.ValidateConfig(); err != nil {
		log.Fatalf("moderation config error: %v", err)
	}

	userAuthClient := httpadapter.NewUserSSOAuthClient(
		cfg.UserServiceBaseURL,
		time.Duration(cfg.UserServiceTimeoutSeconds)*time.Second,
	)
	handler := httpadapter.NewHandler(
		service,
		cfg.MaxTextBytes,
		cfg.MaxFileBytes,
		cfg.AdminAPIKey,
		cfg.AdminPanelSigningSecret,
		userAuthClient,
	)
	router := handler.Router()

	routes := enabledKafkaRoutes(cfg.KafkaRoutes)
	if len(cfg.KafkaBrokers) > 0 && len(routes) > 0 {
		for _, route := range routes {
			startKafkaPipeline(ctx, cfg, service, route)
		}
		if cfg.EODEnabled {
			startEODScheduler(ctx, cfg, service, routes)
		}
	} else {
		log.Printf("kafka moderation pipeline disabled: brokers/routes are not configured")
	}

	srv := &http.Server{
		Addr:              cfg.HTTPAddr,
		Handler:           router,
		ReadHeaderTimeout: 10 * time.Second,
	}

	go func() {
		<-ctx.Done()
		shutdownCtx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
		defer cancel()
		if err := srv.Shutdown(shutdownCtx); err != nil && !errors.Is(err, http.ErrServerClosed) {
			log.Printf("http shutdown error: %v", err)
		}
	}()

	log.Printf("starting moderation service on %s", cfg.HTTPAddr)
	if err := srv.ListenAndServe(); err != nil && !errors.Is(err, http.ErrServerClosed) {
		log.Fatalf("http server error: %v", err)
	}
}

func enabledKafkaRoutes(routes []infra.KafkaRoute) []infra.KafkaRoute {
	normalized := make([]infra.KafkaRoute, 0, len(routes))
	for _, route := range routes {
		source := strings.TrimSpace(route.SourceService)
		jobs := strings.TrimSpace(route.JobsTopic)
		results := strings.TrimSpace(route.ResultsTopic)
		group := strings.TrimSpace(route.GroupID)
		if source == "" || jobs == "" || results == "" {
			continue
		}
		if group == "" {
			group = "moderation-service-" + source
		}
		normalized = append(normalized, infra.KafkaRoute{
			SourceService: source,
			JobsTopic:     jobs,
			ResultsTopic:  results,
			GroupID:       group,
		})
	}
	return normalized
}

func startKafkaPipeline(ctx context.Context, cfg *infra.Config, service *app.ModerationService, route infra.KafkaRoute) {
	workers := cfg.KafkaWorkers
	if workers < 1 {
		workers = 1
	}
	resultsProducer := kafkaadapter.NewProducer(cfg.KafkaBrokers, route.ResultsTopic)
	go func() {
		<-ctx.Done()
		_ = resultsProducer.Close()
	}()

	for i := 0; i < workers; i++ {
		consumer := kafkaadapter.NewConsumer(cfg.KafkaBrokers, route.JobsTopic, route.GroupID)
		go func(workerID int, c *kafkaadapter.Consumer) {
			defer c.Close()
			err := c.Consume(ctx, func(ctx context.Context, msg kafkago.Message) error {
				var job domain.ModerationJob
				if err := json.Unmarshal(msg.Value, &job); err != nil {
					log.Printf("worker=%d invalid moderation job payload: %v", workerID, err)
					return nil
				}
				if strings.TrimSpace(job.EventID) == "" {
					job.EventID = fmt.Sprintf("%d", time.Now().UTC().UnixNano())
				}
				if job.RequestedAt.IsZero() {
					job.RequestedAt = time.Now().UTC()
				}
				if strings.TrimSpace(job.SourceService) == "" {
					job.SourceService = route.SourceService
				}
				if !strings.EqualFold(strings.TrimSpace(job.SourceService), route.SourceService) {
					log.Printf("worker=%d source mismatch in topic=%s: payload_source=%s route_source=%s; forcing route source", workerID, route.JobsTopic, job.SourceService, route.SourceService)
					job.SourceService = route.SourceService
				}
				result := service.ProcessJob(ctx, job)
				payload, err := json.Marshal(result)
				if err != nil {
					log.Printf("worker=%d marshal moderation result failed: %v", workerID, err)
					return nil
				}
				key := []byte(result.SourceService + ":" + result.EntityType + ":" + result.EntityID)
				if err := resultsProducer.Write(ctx, key, payload); err != nil {
					log.Printf("worker=%d publish moderation result failed: %v", workerID, err)
				}
				return nil
			})
			if err != nil && !errors.Is(err, context.Canceled) {
				log.Printf("worker=%d moderation consumer error: %v", workerID, err)
			}
		}(i+1, consumer)
	}

	log.Printf(
		"kafka moderation pipeline started: source=%s workers=%d group=%s jobs_topic=%s results_topic=%s",
		route.SourceService,
		workers,
		route.GroupID,
		route.JobsTopic,
		route.ResultsTopic,
	)
}

func startEODScheduler(ctx context.Context, cfg *infra.Config, service *app.ModerationService, routes []infra.KafkaRoute) {
	if len(routes) == 0 {
		return
	}
	jobsProducers := make(map[string]*kafkaadapter.Producer, len(routes))
	for _, route := range routes {
		source := strings.TrimSpace(route.SourceService)
		if source == "" {
			continue
		}
		if _, exists := jobsProducers[source]; exists {
			continue
		}
		jobsProducers[source] = kafkaadapter.NewProducer(cfg.KafkaBrokers, route.JobsTopic)
	}
	if len(jobsProducers) == 0 {
		return
	}

	go func() {
		defer func() {
			for _, producer := range jobsProducers {
				_ = producer.Close()
			}
		}()
		for {
			next := nextDailyRun(time.Now().UTC(), cfg.EODHour, cfg.EODMinute)
			timer := time.NewTimer(time.Until(next))
			select {
			case <-ctx.Done():
				timer.Stop()
				return
			case <-timer.C:
			}

			jobs, changed, err := service.BuildEODJobs(ctx)
			if err != nil {
				log.Printf("end_of_day moderation build failed: %v", err)
				continue
			}
			if !changed || len(jobs) == 0 {
				log.Printf("end_of_day moderation skipped: lexicon is unchanged or no state records")
				continue
			}

			dispatched := 0
			skipped := 0
			for _, job := range jobs {
				producer, exists := jobsProducers[strings.TrimSpace(job.SourceService)]
				if !exists {
					skipped++
					log.Printf("end_of_day skip job: unknown source_service=%q entity_type=%s entity_id=%s", job.SourceService, job.EntityType, job.EntityID)
					continue
				}
				payload, err := json.Marshal(job)
				if err != nil {
					skipped++
					continue
				}
				key := []byte(job.SourceService + ":" + job.EntityType + ":" + job.EntityID)
				if err := producer.Write(ctx, key, payload); err != nil {
					log.Printf("end_of_day publish job failed: %v", err)
					skipped++
					continue
				}
				dispatched++
			}
			log.Printf("end_of_day moderation dispatched %d recheck jobs (skipped=%d)", dispatched, skipped)
		}
	}()
}

func nextDailyRun(now time.Time, hour int, minute int) time.Time {
	if hour < 0 || hour > 23 {
		hour = 23
	}
	if minute < 0 || minute > 59 {
		minute = 0
	}
	next := time.Date(now.Year(), now.Month(), now.Day(), hour, minute, 0, 0, now.Location())
	if !next.After(now) {
		next = next.Add(24 * time.Hour)
	}
	return next
}
