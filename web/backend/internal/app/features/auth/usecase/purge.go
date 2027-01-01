package usecase

import (
	"context"
	"log/slog"
	"time"
)

const purgeInterval = time.Hour

func (s *Service) purgeLoop(ctx context.Context) {
	ticker := time.NewTicker(purgeInterval)
	defer ticker.Stop()
	for {
		// Also at start: a server that restarts or sleeps often may never
		// reach the first tick.
		if err := s.repo.Purge(ctx, s.now(), s.refreshTTL); err != nil && ctx.Err() == nil {
			slog.Error("purging expired auth rows failed", "error", err)
		}
		select {
		case <-ctx.Done():
			return
		case <-ticker.C:
		}
	}
}
