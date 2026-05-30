package infra

import (
	"os"
	"strconv"
	"strings"
	"time"

	"project-service-main/internal/domain"
)

type Config struct {
	HTTPAddr                  string
	GRPCAddr                  string
	GRPCEnabled               bool
	GRPCReflection            bool
	AuthJWTIssuer             string
	AuthJWTAudience           string
	AuthJWTJWKSURL            string
	AuthJWTPublicKeyPEM       string
	AuthJWTJWKSCacheTTL       time.Duration
	AuthJWTHTTPTimeout        time.Duration
	AuthTrustedInternalToken  string
	AdminPanelSigningSecret   string
	UserServiceBaseURL        string
	UserInternalAPIToken      string
	SafeModeCacheTTL          time.Duration
	PostgresDSN               string
	ProjectRedisAddr          string
	ProjectRedisPassword      string
	ProjectRedisDB            int
	ProjectRedisTTL           time.Duration
	FilesPath                 string
	ChatServiceGRPCAddr       string
	ChatServiceURL            string
	ChatServiceInternalToken  string
	ChatServiceTimeout        time.Duration
	UserChatInviteBaseURL     string
	LogLevel                  string
	AllowedOrigins            []string
	MigrationsPath            string
	MigrationsEnabled         bool
	WSTokenSecret             string
	WSTokenTTL                time.Duration
	WSInternalToken           string
	NotificationInternalToken string
	WSSingleUse               bool
	ModerationEnabled         bool
	ModerationBrokers         string
	ModerationJobsTopic       string
	ModerationResultsTopic    string
	ModerationGroupID         string
	ModerationPartitions      int
	ModerationSourceService   string
}

func LoadConfig() (*Config, error) {
	// Простая загрузка из env - в реале используйте viper/envconfig
	httpAddr := os.Getenv("HTTP_ADDR")
	if httpAddr == "" {
		httpAddr = ":8080"
	}
	grpcAddr := strings.TrimSpace(os.Getenv("PROJECT_GRPC_ADDR"))
	if grpcAddr == "" {
		grpcAddr = ":9094"
	}
	grpcEnabled := true
	if raw := strings.TrimSpace(os.Getenv("PROJECT_GRPC_ENABLED")); raw != "" {
		switch strings.ToLower(raw) {
		case "0", "false", "no", "off":
			grpcEnabled = false
		}
	}
	grpcReflection := true
	if raw := strings.TrimSpace(os.Getenv("PROJECT_GRPC_ENABLE_REFLECTION")); raw != "" {
		switch strings.ToLower(raw) {
		case "0", "false", "no", "off":
			grpcReflection = false
		}
	}
	authJWTIssuer := firstNonEmpty(os.Getenv("AUTH_JWT_ISSUER"), "http://user-service:8080")
	authJWTAudience := firstNonEmpty(os.Getenv("AUTH_JWT_AUDIENCE"), "flexikanban-services")
	authJWTJWKSURL := strings.TrimSpace(os.Getenv("AUTH_JWT_JWKS_URL"))
	if authJWTJWKSURL == "" {
		authJWTJWKSURL = strings.TrimRight(authJWTIssuer, "/") + "/.well-known/jwks.json"
	}
	authJWTPublicKeyPEM := os.Getenv("AUTH_JWT_PUBLIC_KEY_PEM")
	authJWTJWKSCacheTTL := defaultDuration(os.Getenv("AUTH_JWT_JWKS_CACHE_TTL"), 10*time.Minute)
	authJWTHTTPTimeout := defaultDuration(os.Getenv("AUTH_JWT_HTTP_TIMEOUT"), 3*time.Second)
	authTrustedInternalToken := strings.TrimSpace(os.Getenv("PROJECT_AUTH_INTERNAL_TOKEN"))
	adminPanelSigningSecret := firstNonEmpty(os.Getenv("PROJECT_ADMIN_PANEL_SIGNING_SECRET"), os.Getenv("ADMIN_PANEL_REQUEST_SIGNING_SECRET"))
	userServiceBaseURL := firstNonEmpty(
		os.Getenv("PROJECT_USER_SERVICE_BASE_URL"),
		os.Getenv("USER_SERVICE_BASE_URL"),
		authJWTIssuer,
	)
	userInternalAPIToken := firstNonEmpty(
		os.Getenv("PROJECT_USER_INTERNAL_API_TOKEN"),
		os.Getenv("USER_INTERNAL_API_TOKEN"),
		authTrustedInternalToken,
	)
	safeModeCacheTTL := defaultDuration(
		firstNonEmpty(os.Getenv("USER_SAFE_MODE_CACHE_TTL"), os.Getenv("USER_SERVICE_SAFE_MODE_CACHE_TTL")),
		5*time.Second,
	)
	dsn := os.Getenv("POSTGRES_DSN")
	if dsn == "" {
		return nil, domain.ErrPostgresDSNRequired
	}
	projectRedisAddr := strings.TrimSpace(os.Getenv("PROJECT_REDIS_ADDR"))
	projectRedisPassword := os.Getenv("PROJECT_REDIS_PASSWORD")
	projectRedisDB := getenvIntWithDefault("PROJECT_REDIS_DB", 0)
	projectRedisTTL := defaultDuration(os.Getenv("PROJECT_REDIS_TTL"), 5*time.Minute)
	chatServiceGRPCAddr := firstNonEmpty(os.Getenv("PROJECT_CHAT_SERVICE_GRPC_ADDR"), os.Getenv("CHAT_SERVICE_GRPC_ADDR"), "chat-service:9095")
	chatServiceURL := firstNonEmpty(os.Getenv("PROJECT_CHAT_SERVICE_URL"), os.Getenv("CHAT_SERVICE_URL"))
	chatServiceInternalToken := firstNonEmpty(os.Getenv("PROJECT_CHAT_SERVICE_INTERNAL_TOKEN"), os.Getenv("CHAT_INTERNAL_TOKEN"))
	chatServiceTimeout := defaultDuration(os.Getenv("PROJECT_CHAT_SERVICE_TIMEOUT"), 3*time.Second)
	userChatInviteBaseURL := firstNonEmpty(os.Getenv("PROJECT_USER_CHAT_INVITE_BASE_URL"), "/friends/invite")

	files := os.Getenv("FILES_PATH")
	if files == "" {
		files = "./data/files"
	}
	migrationsPath := strings.TrimSpace(os.Getenv("MIGRATIONS_PATH"))
	migrationsEnabled := true
	if raw := strings.TrimSpace(os.Getenv("MIGRATIONS_ENABLED")); raw != "" {
		switch strings.ToLower(raw) {
		case "0", "false", "no", "off":
			migrationsEnabled = false
		}
	}

	wsTokenSecret := strings.TrimSpace(os.Getenv("WS_TOKEN_SECRET"))
	wsTokenTTL := 60 * time.Second
	if raw := strings.TrimSpace(os.Getenv("WS_TOKEN_TTL")); raw != "" {
		if parsed, err := time.ParseDuration(raw); err == nil {
			wsTokenTTL = parsed
		}
	} else if rawSeconds := strings.TrimSpace(os.Getenv("WS_TOKEN_TTL_SECONDS")); rawSeconds != "" {
		if seconds, err := strconv.Atoi(rawSeconds); err == nil {
			wsTokenTTL = time.Duration(seconds) * time.Second
		}
	}
	wsInternalToken := strings.TrimSpace(os.Getenv("WS_INTERNAL_TOKEN"))
	notificationInternalToken := firstNonEmpty(
		os.Getenv("NOTIFICATION_INTERNAL_TOKEN"),
		wsInternalToken,
	)
	wsSingleUse := true
	if raw := strings.TrimSpace(os.Getenv("WS_TOKEN_SINGLE_USE")); raw != "" {
		switch strings.ToLower(raw) {
		case "0", "false", "no", "off":
			wsSingleUse = false
		}
	}
	moderationEnabled := true
	if raw := strings.TrimSpace(os.Getenv("MODERATION_ENABLED")); raw != "" {
		switch strings.ToLower(raw) {
		case "0", "false", "no", "off":
			moderationEnabled = false
		}
	}

	var allowedOrigins []string
	if origins := os.Getenv("ALLOWED_ORIGINS"); origins != "" {
		for _, origin := range strings.Split(origins, ",") {
			trimmed := strings.TrimSpace(origin)
			if trimmed != "" {
				allowedOrigins = append(allowedOrigins, trimmed)
			}
		}
	}

	return &Config{
		HTTPAddr:                  httpAddr,
		GRPCAddr:                  grpcAddr,
		GRPCEnabled:               grpcEnabled,
		GRPCReflection:            grpcReflection,
		AuthJWTIssuer:             authJWTIssuer,
		AuthJWTAudience:           authJWTAudience,
		AuthJWTJWKSURL:            authJWTJWKSURL,
		AuthJWTPublicKeyPEM:       authJWTPublicKeyPEM,
		AuthJWTJWKSCacheTTL:       authJWTJWKSCacheTTL,
		AuthJWTHTTPTimeout:        authJWTHTTPTimeout,
		AuthTrustedInternalToken:  authTrustedInternalToken,
		AdminPanelSigningSecret:   adminPanelSigningSecret,
		UserServiceBaseURL:        userServiceBaseURL,
		UserInternalAPIToken:      userInternalAPIToken,
		SafeModeCacheTTL:          safeModeCacheTTL,
		PostgresDSN:               dsn,
		ProjectRedisAddr:          projectRedisAddr,
		ProjectRedisPassword:      projectRedisPassword,
		ProjectRedisDB:            projectRedisDB,
		ProjectRedisTTL:           projectRedisTTL,
		FilesPath:                 files,
		ChatServiceGRPCAddr:       chatServiceGRPCAddr,
		ChatServiceURL:            chatServiceURL,
		ChatServiceInternalToken:  chatServiceInternalToken,
		ChatServiceTimeout:        chatServiceTimeout,
		UserChatInviteBaseURL:     userChatInviteBaseURL,
		LogLevel:                  "info",
		AllowedOrigins:            allowedOrigins,
		MigrationsPath:            migrationsPath,
		MigrationsEnabled:         migrationsEnabled,
		WSTokenSecret:             wsTokenSecret,
		WSTokenTTL:                wsTokenTTL,
		WSInternalToken:           wsInternalToken,
		NotificationInternalToken: notificationInternalToken,
		WSSingleUse:               wsSingleUse,
		ModerationEnabled:         moderationEnabled,
		ModerationBrokers: firstNonEmpty(
			os.Getenv("PROJECT_MODERATION_KAFKA_BROKERS"),
			os.Getenv("MODERATION_KAFKA_BROKERS"),
			"kafka-moderation:9092",
		),
		ModerationJobsTopic: firstNonEmpty(
			os.Getenv("PROJECT_MODERATION_KAFKA_JOBS_TOPIC"),
			os.Getenv("MODERATION_KAFKA_PROJECT_JOBS_TOPIC"),
			os.Getenv("MODERATION_KAFKA_JOBS_TOPIC"),
			"moderation-project-jobs",
		),
		ModerationResultsTopic: firstNonEmpty(
			os.Getenv("PROJECT_MODERATION_KAFKA_RESULTS_TOPIC"),
			os.Getenv("MODERATION_KAFKA_PROJECT_RESULTS_TOPIC"),
			os.Getenv("MODERATION_KAFKA_RESULTS_TOPIC"),
			"moderation-project-results",
		),
		ModerationGroupID: firstNonEmpty(
			os.Getenv("PROJECT_MODERATION_KAFKA_GROUP_ID"),
			os.Getenv("MODERATION_KAFKA_GROUP_ID"),
			"project-service-moderation-results",
		),
		ModerationPartitions: maxInt(
			getenvIntWithDefault("PROJECT_MODERATION_KAFKA_PARTITIONS",
				getenvIntWithDefault("MODERATION_KAFKA_PARTITIONS", 6),
			),
			1,
		),
		ModerationSourceService: firstNonEmpty(os.Getenv("MODERATION_SOURCE_SERVICE"), "project-service"),
	}, nil
}

func getenvIntWithDefault(key string, fallback int) int {
	raw := strings.TrimSpace(os.Getenv(key))
	if raw == "" {
		return fallback
	}
	parsed, err := strconv.Atoi(raw)
	if err != nil {
		return fallback
	}
	return parsed
}

func maxInt(left int, right int) int {
	if left > right {
		return left
	}
	return right
}

func firstNonEmpty(values ...string) string {
	for _, value := range values {
		if strings.TrimSpace(value) != "" {
			return strings.TrimSpace(value)
		}
	}
	return ""
}

func defaultDuration(raw string, fallback time.Duration) time.Duration {
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" {
		return fallback
	}
	parsed, err := time.ParseDuration(trimmed)
	if err != nil || parsed <= 0 {
		return fallback
	}
	return parsed
}
