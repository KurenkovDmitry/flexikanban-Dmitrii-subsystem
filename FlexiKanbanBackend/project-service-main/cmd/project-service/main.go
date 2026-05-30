package main

import (
	"context"
	"crypto/rand"
	"database/sql"
	"encoding/json"
	"errors"
	"log"
	"net/http"
	"os"
	"os/signal"
	"strings"
	"syscall"
	"time"

	"github.com/go-chi/chi/v5"
	"github.com/google/uuid"
	_ "github.com/lib/pq"
	httpSwagger "github.com/swaggo/http-swagger"

	_ "project-service-main/docs"
	cacheadapter "project-service-main/internal/adapters/cache"
	chatadapter "project-service-main/internal/adapters/chatservice"
	"project-service-main/internal/adapters/db"
	grpcadapter "project-service-main/internal/adapters/grpc"
	httpadapter "project-service-main/internal/adapters/http"
	metricsadapter "project-service-main/internal/adapters/metrics"
	"project-service-main/internal/adapters/storage"
	wsadapter "project-service-main/internal/adapters/websocket"
	"project-service-main/internal/app"
	"project-service-main/internal/chatsync"
	"project-service-main/internal/infra"
	"project-service-main/internal/invite"
	"project-service-main/internal/kafka"
	"project-service-main/internal/moderation"
	"project-service-main/internal/ports"
	usersync "project-service-main/internal/sync"
	syncpb "project-service-main/internal/sync/pb"
	chateventv1 "project-service-main/proto/chat/event/v1"
	notificationv1 "project-service-main/proto/notification/v1"
)

func main() {
	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	cfg, err := infra.LoadConfig()
	if err != nil {
		log.Fatalf("config error: %v", err)
	}

	sqlDB, err := sql.Open("postgres", cfg.PostgresDSN)
	if err != nil {
		log.Fatalf("postgres open: %v", err)
	}
	defer sqlDB.Close()

	if err := sqlDB.PingContext(ctx); err != nil {
		log.Fatalf("postgres ping: %v", err)
	}

	if err := infra.RunMigrations(sqlDB, cfg); err != nil {
		log.Fatalf("migrations error: %v", err)
	}

	projectRepo := db.NewPostgresProjectRepository(sqlDB)
	architectureRepo := db.NewPostgresArchitectureRepository(sqlDB)
	boardRepo := db.NewPostgresBoardRepository(sqlDB)
	columnRepo := db.NewPostgresColumnRepository(sqlDB)
	taskRepo := db.NewPostgresTaskRepository(sqlDB)
	projectFeatureStore := db.NewPostgresProjectFeatureStore(sqlDB)
	notificationRepo := db.NewPostgresNotificationRepository(sqlDB)
	userLookupRepo := db.NewPostgresUserRepository(sqlDB)
	invitationRepo := db.NewPostgresInvitationRepository(sqlDB)
	accessRepo := db.NewPostgresAccessRepository(sqlDB)
	chatLinkRepo := db.NewPostgresChatLinkRepository(sqlDB)
	globalUserChatRepo := db.NewPostgresGlobalUserChatRepository(sqlDB)
	fileStorage, err := storage.NewLocalFileStorage(cfg.FilesPath)
	if err != nil {
		log.Fatalf("file storage error: %v", err)
	}

	var projectCache ports.ProjectCache
	if strings.TrimSpace(cfg.ProjectRedisAddr) != "" {
		redisCache := cacheadapter.NewProjectRedisCache(
			cfg.ProjectRedisAddr,
			cfg.ProjectRedisPassword,
			cfg.ProjectRedisDB,
			cfg.ProjectRedisTTL,
		)
		redisPingCtx, cancelRedisPing := context.WithTimeout(ctx, 3*time.Second)
		redisPingErr := redisCache.Ping(redisPingCtx)
		cancelRedisPing()
		if redisPingErr != nil {
			log.Printf("project redis disabled: ping failed: %v", redisPingErr)
			_ = redisCache.Close()
		} else {
			projectCache = redisCache
			defer func() {
				if err := redisCache.Close(); err != nil {
					log.Printf("project redis close error: %v", err)
				}
			}()
			log.Printf("project redis enabled: %s", cfg.ProjectRedisAddr)
		}
	}

	projectUC := app.NewProjectUseCase(projectRepo, architectureRepo, boardRepo, columnRepo, taskRepo, fileStorage, projectCache)
	architectureUC := app.NewArchitectureUseCase(architectureRepo)
	notificationUC := app.NewNotificationUseCase(notificationRepo)
	boardUC := app.NewBoardUseCase(boardRepo, fileStorage)
	columnUC := app.NewColumnUseCase(columnRepo)
	dwhUC := app.NewDWHUseCase(projectRepo, boardRepo, columnRepo, projectFeatureStore, boardUC, columnUC)
	taskUC := app.NewTaskUseCase(taskRepo, boardRepo, projectRepo, fileStorage, projectCache)
	accessUC := app.NewAccessUseCase(accessRepo)
	chatLinkUC := app.NewChatLinkUseCase(accessUC, chatLinkRepo)
	userDirectoryRepo := db.NewPostgresUserDirectoryRepository(sqlDB)
	var chatProvisioner ports.ChatProvisioner
	chatGRPCClient, err := grpcadapter.NewChatProvisionClient(cfg.ChatServiceGRPCAddr, cfg.ChatServiceTimeout)
	if err != nil {
		log.Printf("chat-service grpc provisioner disabled: %v", err)
	} else if chatGRPCClient != nil {
		chatProvisioner = chatGRPCClient
		defer func() {
			if err := chatGRPCClient.Close(); err != nil {
				log.Printf("chat-service grpc close error: %v", err)
			}
		}()
		log.Printf("chat-service provisioner: grpc %s", cfg.ChatServiceGRPCAddr)
	}
	if chatProvisioner == nil {
		chatHTTPClient := chatadapter.NewClient(cfg.ChatServiceURL, cfg.ChatServiceInternalToken, cfg.ChatServiceTimeout)
		if chatHTTPClient != nil {
			chatProvisioner = chatHTTPClient
			log.Printf("chat-service provisioner fallback: http %s", cfg.ChatServiceURL)
		}
	}
	autoChatUC := app.NewAutoChatUseCase(accessUC, projectRepo, boardRepo, taskRepo, chatLinkRepo, chatProvisioner)
	userChatUC := app.NewUserChatUseCase(accessUC, userDirectoryRepo, chatLinkRepo, chatProvisioner)
	globalUserChatUC := app.NewGlobalUserChatUseCase(userDirectoryRepo, globalUserChatRepo, chatProvisioner)
	moderationRepo := moderation.NewRepository(sqlDB)

	var moderationPublisher moderation.Publisher
	if cfg.ModerationEnabled {
		if err := kafka.EnsureTopicsWithSpec(ctx, cfg.ModerationBrokers, cfg.ModerationPartitions, 1, cfg.ModerationJobsTopic, cfg.ModerationResultsTopic); err != nil {
			log.Printf("ensure moderation topics: %v", err)
		}
		jobsProducer, err := kafka.NewJSONProducer(cfg.ModerationBrokers, cfg.ModerationJobsTopic)
		if err != nil {
			log.Printf("moderation jobs producer disabled: %v", err)
		} else {
			moderationPublisher = moderation.NewKafkaPublisher(jobsProducer, cfg.ModerationSourceService)
			defer jobsProducer.Close()
		}
	}

	inviteCfg := invite.LoadConfig()
	if err := kafka.EnsureTopics(ctx, inviteCfg.Brokers, inviteCfg.Topic); err != nil {
		log.Printf("ensure invite email topic: %v", err)
	}
	emailSender, err := kafka.NewEmailSender(inviteCfg.Brokers, inviteCfg.SchemaRegistryURL, inviteCfg.Topic)
	if err != nil {
		log.Fatalf("email sender error: %v", err)
	}
	defer emailSender.Close()
	inviteUC := app.NewInvitationUseCase(projectRepo, invitationRepo, userLookupRepo, emailSender, inviteCfg.InviteBaseURL, inviteCfg.TokenTTL)
	projectUC.SetFeatureStore(projectFeatureStore)
	architectureUC.SetFeatureStore(projectFeatureStore)
	boardUC.SetColumnRepository(columnRepo)
	boardUC.SetTaskRepository(taskRepo)
	boardUC.SetFeatureStore(projectFeatureStore)
	columnUC.SetBoardRepository(boardRepo)
	columnUC.SetTaskRepository(taskRepo)
	columnUC.SetFeatureStore(projectFeatureStore)
	taskUC.SetFeatureStore(projectFeatureStore)
	inviteUC.SetFeatureStore(projectFeatureStore)
	inviteUC.SetHierarchyRepositories(boardRepo, taskRepo)

	wsSecret := []byte(cfg.WSTokenSecret)
	if len(wsSecret) == 0 {
		wsSecret = make([]byte, 32)
		if _, err := rand.Read(wsSecret); err != nil {
			log.Fatalf("ws token secret: %v", err)
		}
		log.Printf("WS_TOKEN_SECRET missing, using ephemeral secret")
	}
	wsTokens, err := wsadapter.NewTokenManager(wsSecret, cfg.WSTokenTTL, cfg.WSSingleUse)
	if err != nil {
		log.Fatalf("ws token manager: %v", err)
	}
	projectMetrics := metricsadapter.NewProjectMetrics(sqlDB)
	wsHub := wsadapter.NewHub()
	recentGlobalUserChatNotifier := wsadapter.NewRecentGlobalUserChatNotifier(wsHub)
	accessSessionValidator := httpadapter.NewUserServiceAccessSessionValidator(
		cfg.UserServiceBaseURL,
		cfg.UserInternalAPIToken,
		cfg.AuthJWTHTTPTimeout,
	)
	if accessSessionValidator == nil {
		log.Printf("access-session validator disabled: user-service internal API config is incomplete")
	}

	projectHandler := httpadapter.NewProjectHandler(
		projectUC,
		dwhUC,
		architectureUC,
		notificationUC,
		boardUC,
		columnUC,
		taskUC,
		inviteUC,
		accessUC,
		chatLinkUC,
		autoChatUC,
		userChatUC,
		globalUserChatUC,
		wsHub,
		wsTokens,
		accessSessionValidator,
		moderationPublisher,
		httpadapter.NewDBChatUserProfileLookup(sqlDB),
		cfg.UserChatInviteBaseURL,
		cfg.AllowedOrigins,
		cfg.WSInternalToken,
		cfg.NotificationInternalToken,
		projectMetrics,
	)

	if cfg.ModerationEnabled {
		startModerationResultConsumer(
			ctx,
			cfg.ModerationBrokers,
			cfg.ModerationGroupID,
			cfg.ModerationResultsTopic,
			cfg.ModerationSourceService,
			moderationRepo,
			projectHandler.BroadcastModerationUpdate,
		)
	}

	jwtVerifier, err := httpadapter.NewJWTVerifier(httpadapter.JWTVerifierConfig{
		Issuer:       cfg.AuthJWTIssuer,
		Audience:     cfg.AuthJWTAudience,
		JWKSURL:      cfg.AuthJWTJWKSURL,
		PublicKeyPEM: cfg.AuthJWTPublicKeyPEM,
		JWKSCacheTTL: cfg.AuthJWTJWKSCacheTTL,
		HTTPTimeout:  cfg.AuthJWTHTTPTimeout,
	})
	if err != nil {
		log.Fatalf("jwt verifier error: %v", err)
	}
	safeModeResolver := httpadapter.NewDBSafeModeResolver(sqlDB, cfg.SafeModeCacheTTL)
	if safeModeResolver == nil {
		log.Printf("safe-mode resolver disabled: local users database is unavailable")
	}

	baseUserRepo := usersync.NewUserRepository(sqlDB)
	safeModeNotifier := wsadapter.NewSafeModeNotifier(wsHub, projectMetrics)
	userRepo := usersync.NewObservedUserRepository(
		baseUserRepo,
		func(ctx context.Context, userID uuid.UUID) (bool, bool, error) {
			return usersync.LookupStoredSafeMode(ctx, sqlDB, userID)
		},
		safeModeResolver,
		safeModeNotifier,
		projectMetrics,
	)
	// User sync can be disabled or mocked to run the service standalone.
	syncMode, rawMode, ok := usersync.LoadMode()
	if !ok {
		log.Printf("user-sync: unknown USER_SYNC_MODE=%q, defaulting to %s", rawMode, usersync.ModeKafka)
	}
	switch syncMode {
	case usersync.ModeKafka:
		syncCfg := usersync.LoadConfig()
		if err := kafka.EnsureTopics(ctx, syncCfg.Brokers, syncCfg.Topic, syncCfg.AckTopic); err != nil {
			log.Printf("ensure kafka topics: %v", err)
		}

		ackProducer, err := kafka.NewProducer[*syncpb.Ack](syncCfg.Brokers, syncCfg.AckTopic)
		if err != nil {
			log.Fatalf("user-sync ack producer: %v", err)
		}
		defer ackProducer.Close()

		startUserSyncConsumer(ctx, syncCfg, userRepo, ackProducer)
	case usersync.ModeGRPC:
		grpcSyncCfg := grpcadapter.LoadUserSyncClientConfigFromEnv()
		client, err := grpcadapter.NewUserSyncClient(grpcSyncCfg)
		if err != nil {
			log.Fatalf("user-sync grpc client: %v", err)
		}
		defer client.Close()
		startUserSyncGRPC(ctx, grpcSyncCfg, client, userRepo)
	case usersync.ModeMock:
		if err := usersync.SeedMockUser(ctx, userRepo); err != nil {
			log.Printf("user-sync mock seed error: %v", err)
		}
		log.Printf("user-sync mode: mock")
	case usersync.ModeDisabled:
		log.Printf("user-sync disabled")
	}

	chatMode, rawChatMode, ok := chatsync.LoadMode()
	if !ok {
		log.Printf("chat-sync: unknown CHAT_SYNC_MODE=%q, defaulting to %s", rawChatMode, chatsync.ModeKafka)
	}
	switch chatMode {
	case chatsync.ModeKafka:
		chatCfg := chatsync.LoadConfig()
		if err := kafka.EnsureTopics(ctx, chatCfg.Brokers, chatCfg.Topic); err != nil {
			log.Printf("ensure chat topics: %v", err)
		}
		chatRepo := chatsync.NewRepository(sqlDB)
		chatHandler := chatsync.NewHandler(chatRepo, chatCfg, recentGlobalUserChatNotifier)
		startChatSyncConsumer(ctx, chatCfg, chatHandler)
	case chatsync.ModeMock:
		chatCfg := chatsync.LoadConfig()
		chatRepo := chatsync.NewRepository(sqlDB)
		seed, err := chatsync.SeedMock(ctx, chatRepo, chatCfg)
		if err != nil {
			log.Printf("chat-sync mock seed error: %v", err)
			break
		}
		if seed != nil {
			log.Printf("chat-sync mock user: %s", seed.UserID)
			log.Printf("chat-sync mock seeded: project=%s kanban=%s task=%s", seed.ProjectID, seed.KanbanID, seed.TaskID)
			log.Printf("chat-sync mock chats: project_chat_id=%s kanban_chat_id=%s task_chat_id=%s", seed.ProjectChatID, seed.KanbanChatID, seed.TaskChatID)
		}
		log.Printf("chat-sync mode: mock")
	case chatsync.ModeDisabled:
		log.Printf("chat-sync disabled")
	}

	router := chi.NewRouter()
	router.Use(projectMetrics.Middleware)
	router.Use(httpadapter.SecurityMiddleware(cfg.AllowedOrigins))
	router.Use(httpadapter.RequestAuthMiddleware(jwtVerifier, cfg.AuthTrustedInternalToken, safeModeResolver, cfg.AdminPanelSigningSecret))
	router.Handle("/metrics", projectMetrics.Handler())
	router.Mount("/chats", projectHandler.ChatRoutes())
	router.Mount("/projects", projectHandler.Routes())
	router.Get("/swagger/*", httpSwagger.WrapHandler)

	srv := &http.Server{
		Addr:              cfg.HTTPAddr,
		Handler:           router,
		ReadHeaderTimeout: 10 * time.Second,
	}

	var grpcServer *grpcadapter.Server
	var grpcErrCh <-chan error
	if cfg.GRPCEnabled {
		grpcServer = grpcadapter.NewServer(grpcadapter.ServerConfig{
			Address:          cfg.GRPCAddr,
			ServiceName:      "project-service",
			EnableReflection: cfg.GRPCReflection,
		})
		notificationv1.RegisterNotificationCandidatesServiceServer(
			grpcServer.Registrar(),
			grpcadapter.NewNotificationCandidatesServer(cfg.NotificationInternalToken, notificationUC),
		)
		startedGrpcErrCh, err := grpcServer.Start()
		if err != nil {
			log.Fatalf("grpc server start error: %v", err)
		}
		grpcErrCh = startedGrpcErrCh
		log.Printf("starting gRPC server on %s", cfg.GRPCAddr)
	}

	httpErrCh := make(chan error, 1)
	go func() {
		log.Printf("starting HTTP server on %s", cfg.HTTPAddr)
		if err := srv.ListenAndServe(); err != nil && !errors.Is(err, http.ErrServerClosed) {
			httpErrCh <- err
		}
		close(httpErrCh)
	}()

	go func() {
		<-ctx.Done()
		shutdownCtx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
		defer cancel()
		if grpcServer != nil {
			grpcServer.GracefulStop()
		}
		if err := srv.Shutdown(shutdownCtx); err != nil && !errors.Is(err, http.ErrServerClosed) {
			log.Printf("http shutdown error: %v", err)
		}
	}()

	select {
	case <-ctx.Done():
		log.Printf("shutdown signal received")
	case err := <-httpErrCh:
		if err != nil {
			log.Printf("http server error: %v", err)
		}
		stop()
	case err := <-grpcErrCh:
		if err != nil {
			log.Printf("grpc server error: %v", err)
		}
		stop()
	}
}

func startUserSyncConsumer(ctx context.Context, cfg usersync.Config, repo usersync.UserRepository, ackProducer usersync.AckProducer) {
	consumer, err := kafka.NewConsumer[*syncpb.User](cfg.Brokers, cfg.GroupID, cfg.Topic)
	if err != nil {
		log.Printf("user-sync consumer disabled: %v", err)
		return
	}

	handler := usersync.NewUserSyncHandler(repo, ackProducer)
	go func() {
		defer consumer.Close()
		if err := consumer.ConsumeWithKey(ctx, handler.HandleMessage); err != nil && !errors.Is(err, context.Canceled) {
			log.Printf("user-sync consumer error: %v", err)
		}
	}()
}

func startChatSyncConsumer(ctx context.Context, cfg chatsync.Config, handler *chatsync.Handler) {
	consumer, err := kafka.NewConsumer[*chateventv1.ChatEvent](cfg.Brokers, cfg.GroupID, cfg.Topic)
	if err != nil {
		log.Printf("chat-sync consumer disabled: %v", err)
		return
	}

	go func() {
		defer consumer.Close()
		if err := consumer.Consume(ctx, handler.HandleEvent); err != nil && !errors.Is(err, context.Canceled) {
			log.Printf("chat-sync consumer error: %v", err)
		}
	}()
}

func startUserSyncGRPC(ctx context.Context, cfg grpcadapter.UserSyncClientConfig, client *grpcadapter.UserSyncClient, repo usersync.UserRepository) {
	if client == nil || repo == nil {
		return
	}

	pollInterval := cfg.PollInterval
	if pollInterval <= 0 {
		pollInterval = 30 * time.Second
	}

	go func() {
		ticker := time.NewTicker(pollInterval)
		defer ticker.Stop()

		fullSync := cfg.FullSyncOnStart
		lastSyncTimestamp := ""

		runSync := func() {
			nextTimestamp, upserted, err := client.SyncOnce(ctx, repo, fullSync, lastSyncTimestamp)
			if err != nil {
				log.Printf("user-sync grpc error: %v", err)
				return
			}
			if nextTimestamp != "" {
				lastSyncTimestamp = nextTimestamp
			}
			fullSync = false
			log.Printf("user-sync grpc: upserted=%d next_sync=%q", upserted, lastSyncTimestamp)
		}

		runSync()
		for {
			select {
			case <-ctx.Done():
				return
			case <-ticker.C:
				runSync()
			}
		}
	}()
}

func startModerationResultConsumer(
	ctx context.Context,
	brokers, groupID, topic, sourceService string,
	repo *moderation.Repository,
	onApplied func(moderation.AppliedEvent),
) {
	if strings.TrimSpace(brokers) == "" || strings.TrimSpace(topic) == "" || repo == nil {
		return
	}
	consumer, err := kafka.NewJSONConsumer(brokers, groupID, topic)
	if err != nil {
		log.Printf("moderation results consumer disabled: %v", err)
		return
	}

	go func() {
		defer consumer.Close()
		err := consumer.Consume(ctx, func(ctx context.Context, _ []byte, payload []byte) error {
			var result moderation.Result
			if err := json.Unmarshal(payload, &result); err != nil {
				return err
			}
			if strings.TrimSpace(result.SourceService) != "" && strings.TrimSpace(result.SourceService) != strings.TrimSpace(sourceService) {
				return nil
			}
			event, err := repo.ApplyResult(ctx, result)
			if err != nil {
				return err
			}
			if event != nil && onApplied != nil {
				onApplied(*event)
			}
			return nil
		})
		if err != nil && !errors.Is(err, context.Canceled) {
			log.Printf("moderation results consumer error: %v", err)
		}
	}()
}
