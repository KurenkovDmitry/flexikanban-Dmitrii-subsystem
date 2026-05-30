package sync

import (
	"os"
	"strings"
)

// Config describes how to connect to Kafka for user synchronization.
type Config struct {
	Brokers  string
	Topic    string
	AckTopic string
	GroupID  string
}

// LoadConfig fills Config from environment variables using sensible defaults.
func LoadConfig() Config {
	brokers := strings.TrimSpace(os.Getenv("KAFKA_USER_SYNC_BOOTSTRAP_SERVERS"))
	if brokers == "" {
		brokers = strings.TrimSpace(os.Getenv("KAFKA_BOOTSTRAP_SERVERS_USER_SYNC"))
	}
	if brokers == "" {
		brokers = "localhost:9092"
	}

	return Config{
		Brokers:  brokers,
		Topic:    firstNonEmpty(os.Getenv("KAFKA_USER_SYNC_TOPIC"), "user-sync-topic"),
		AckTopic: firstNonEmpty(os.Getenv("KAFKA_USER_SYNC_ACK_TOPIC"), "user-sync-acks"),
		GroupID:  firstNonEmpty(os.Getenv("KAFKA_USER_SYNC_GROUP_ID"), "project-service-user-sync"),
	}
}

func firstNonEmpty(values ...string) string {
	for _, v := range values {
		if strings.TrimSpace(v) != "" {
			return strings.TrimSpace(v)
		}
	}
	return ""
}
