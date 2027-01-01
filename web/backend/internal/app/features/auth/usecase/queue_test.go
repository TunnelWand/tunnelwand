package usecase

import (
	"context"
	"testing"
	"time"
)

func TestJobQueueSurvivesAPanickingJob(t *testing.T) {
	q := newJobQueue()
	defer q.close(context.Background())
	// More panics than there are workers.
	for range mailWorkers + 1 {
		q.add(func(context.Context) { panic("job") })
	}
	ran := false
	q.add(func(context.Context) { ran = true })
	q.flush()
	if !ran {
		t.Error("no worker was left")
	}
}

func TestJobQueueBoundsEachJob(t *testing.T) {
	q := newJobQueue()
	defer q.close(context.Background())
	var left time.Duration
	q.add(func(ctx context.Context) {
		if deadline, ok := ctx.Deadline(); ok {
			left = time.Until(deadline)
		}
	})
	q.flush()
	if left <= 0 || left > mailJobTimeout {
		t.Errorf("time left = %v", left)
	}
}

func TestJobQueueRefusesWhenFullOrClosed(t *testing.T) {
	q := newJobQueue()
	release := make(chan struct{})
	block := func(context.Context) { <-release }
	accepted := 0
	for q.add(block) {
		accepted++
	}
	if accepted < mailQueueSize || accepted > mailQueueSize+mailWorkers {
		t.Errorf("accepted %d jobs", accepted)
	}
	// Shutdown gives up on stuck jobs when its context ends.
	ctx, cancel := context.WithCancel(context.Background())
	cancel()
	q.close(ctx)
	if q.add(block) {
		t.Error("a closed queue accepted a job")
	}
	close(release)
}
