package usecase

import (
	"context"
	"strings"
	"time"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

// Options configure a Service.
type Options struct {
	Repo   Repository
	Hasher PasswordHasher
	Tokens TokenIssuer
	Google GoogleVerifier
	// Mailer is nil when email is not configured.
	Mailer Mailer
	// Key is the server's secret, which rate-limit keys are derived from.
	Key        []byte
	RefreshTTL time.Duration
	// PublicURL starts the links sent by email.
	PublicURL string
	Limits    domain.Limits
	// Now is the clock; nil means time.Now.
	Now Clock
}

// Service is the account logic behind the HTTP handlers.
type Service struct {
	repo       Repository
	google     GoogleVerifier
	hasher     PasswordHasher
	tokens     TokenIssuer
	mailer     Mailer
	publicURL  string
	refreshTTL time.Duration
	limits     domain.Limits
	rateSecret []byte
	now        Clock
	// Verification and reset mail have a queue each, so that a flood of
	// sign-ups cannot push password resets out.
	verifyQueue *jobQueue
	resetQueue  *jobQueue
	stopPurge   context.CancelFunc
}

// UTC returns clock, or time.Now if it is nil, telling the time in UTC.
func UTC(clock Clock) Clock {
	if clock == nil {
		clock = time.Now
	}
	return func() time.Time { return clock().UTC() }
}

// New builds a Service and starts its background workers. Call Close to stop
// them.
func New(o Options) *Service {
	ctx, cancel := context.WithCancel(context.Background())
	s := &Service{
		repo:        o.Repo,
		google:      o.Google,
		hasher:      o.Hasher,
		tokens:      o.Tokens,
		mailer:      o.Mailer,
		publicURL:   strings.TrimRight(o.PublicURL, "/"),
		refreshTTL:  o.RefreshTTL,
		limits:      o.Limits,
		rateSecret:  rateKeySecret(o.Key),
		now:         UTC(o.Now),
		verifyQueue: newJobQueue(),
		resetQueue:  newJobQueue(),
		stopPurge:   cancel,
	}
	go s.purgeLoop(ctx)
	return s
}

// Close stops the background workers, finishing queued email first.
func (s *Service) Close(ctx context.Context) {
	s.stopPurge()
	s.verifyQueue.close(ctx)
	s.resetQueue.close(ctx)
}

// Flush waits until queued email has been handed to the mailer.
func (s *Service) Flush() {
	s.verifyQueue.flush()
	s.resetQueue.flush()
}
