package usecase

import (
	"context"
	"log/slog"
	"runtime/debug"
	"sync"
	"time"
)

const (
	mailWorkers   = 2
	mailQueueSize = 100
	// mailJobTimeout is well past what sending takes, so that a stuck database
	// query cannot occupy a worker for good.
	mailJobTimeout = time.Minute
)

// jobQueue runs email jobs after the response has been sent, so that how long a
// request takes says nothing about whether an account exists.
type jobQueue struct {
	mu     sync.Mutex
	closed bool
	jobs   chan func(context.Context)
	// pending counts jobs that are queued or running; idle is signalled when
	// it drops to zero.
	pending int
	idle    *sync.Cond
	workers sync.WaitGroup
	ctx     context.Context
	cancel  context.CancelFunc
}

func newJobQueue() *jobQueue {
	q := &jobQueue{jobs: make(chan func(context.Context), mailQueueSize)}
	q.idle = sync.NewCond(&q.mu)
	q.ctx, q.cancel = context.WithCancel(context.Background())
	for range mailWorkers {
		q.workers.Go(func() {
			for job := range q.jobs {
				q.run(job)
				q.mu.Lock()
				if q.pending--; q.pending == 0 {
					q.idle.Broadcast()
				}
				q.mu.Unlock()
			}
		})
	}
	return q
}

// run runs one job. Nothing above a worker recovers, so a panicking job would
// take the server down.
func (q *jobQueue) run(job func(context.Context)) {
	ctx, cancel := context.WithTimeout(q.ctx, mailJobTimeout)
	defer cancel()
	defer func() {
		// The panic value is not logged: it may hold an address or a token.
		if recover() != nil {
			slog.Error("email job panicked", "stack", string(debug.Stack()))
		}
	}()
	job(ctx)
}

// add queues a job and reports whether it did. A full queue drops the job.
func (q *jobQueue) add(job func(context.Context)) bool {
	q.mu.Lock()
	defer q.mu.Unlock()
	if q.closed {
		return false
	}
	select {
	case q.jobs <- job:
		q.pending++
		return true
	default:
		slog.Error("email queue is full, dropping a message")
		return false
	}
}

// flush waits until no job is queued or running.
func (q *jobQueue) flush() {
	q.mu.Lock()
	defer q.mu.Unlock()
	for q.pending > 0 {
		q.idle.Wait()
	}
}

// close stops accepting jobs and waits for the queued ones until ctx ends.
func (q *jobQueue) close(ctx context.Context) {
	q.mu.Lock()
	if !q.closed {
		q.closed = true
		close(q.jobs)
	}
	q.mu.Unlock()

	done := make(chan struct{})
	go func() {
		q.workers.Wait()
		close(done)
	}()
	select {
	case <-done:
	case <-ctx.Done():
		slog.Warn("shutting down with email still queued")
	}
	q.cancel()
}
