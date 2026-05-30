package grpc

import (
	"errors"
	"fmt"
	"net"

	ggrpc "google.golang.org/grpc"
	"google.golang.org/grpc/health"
	healthpb "google.golang.org/grpc/health/grpc_health_v1"
	"google.golang.org/grpc/reflection"
)

// ServerConfig defines runtime parameters for project-service gRPC server.
type ServerConfig struct {
	Address          string
	ServiceName      string
	EnableReflection bool
}

// Server wraps gRPC runtime and health service.
type Server struct {
	cfg        ServerConfig
	grpcServer *ggrpc.Server
	health     *health.Server
}

// NewServer constructs gRPC server with health endpoint and optional reflection.
func NewServer(cfg ServerConfig) *Server {
	if cfg.Address == "" {
		cfg.Address = ":9094"
	}
	if cfg.ServiceName == "" {
		cfg.ServiceName = "project-service"
	}

	base := ggrpc.NewServer()
	healthSrv := health.NewServer()
	healthpb.RegisterHealthServer(base, healthSrv)

	healthSrv.SetServingStatus("", healthpb.HealthCheckResponse_SERVING)
	healthSrv.SetServingStatus(cfg.ServiceName, healthpb.HealthCheckResponse_SERVING)

	if cfg.EnableReflection {
		reflection.Register(base)
	}

	return &Server{
		cfg:        cfg,
		grpcServer: base,
		health:     healthSrv,
	}
}

func (s *Server) Registrar() ggrpc.ServiceRegistrar {
	if s == nil || s.grpcServer == nil {
		return nil
	}
	return s.grpcServer
}

// Start starts serving gRPC in background and returns async error channel.
func (s *Server) Start() (<-chan error, error) {
	if s == nil || s.grpcServer == nil {
		return nil, fmt.Errorf("grpc server is not initialized")
	}

	lis, err := net.Listen("tcp", s.cfg.Address)
	if err != nil {
		return nil, fmt.Errorf("listen grpc %s: %w", s.cfg.Address, err)
	}

	errCh := make(chan error, 1)
	go func() {
		defer close(errCh)
		if serveErr := s.grpcServer.Serve(lis); serveErr != nil && !errors.Is(serveErr, ggrpc.ErrServerStopped) {
			errCh <- serveErr
		}
	}()

	return errCh, nil
}

// GracefulStop gracefully stops gRPC server.
func (s *Server) GracefulStop() {
	if s == nil || s.grpcServer == nil {
		return
	}
	s.health.SetServingStatus("", healthpb.HealthCheckResponse_NOT_SERVING)
	s.health.SetServingStatus(s.cfg.ServiceName, healthpb.HealthCheckResponse_NOT_SERVING)
	s.grpcServer.GracefulStop()
}
