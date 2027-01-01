package domain

import "time"

// Limit allows Max events in each Window.
type Limit struct {
	Max    int
	Window time.Duration
}

// Limits are the rate limits, counted per client IP (the IP fields), per email
// address (the Email fields), per session, and for the whole server (the Mail
// fields). No window may be longer than MaxLimitWindow.
type Limits struct {
	SignupIP, SignupEmail Limit
	LoginIP, LoginEmail   Limit
	ForgotIP, ForgotEmail Limit
	ResendIP, ResendEmail Limit
	DeleteIP, DeleteEmail Limit
	RefreshIP             Limit
	LogoutIP              Limit
	ResetIP               Limit
	VerifyIP, VerifyEmail Limit
	// GoogleNonceIP and GoogleIP bound starting and finishing Google sign-ins.
	GoogleNonceIP, GoogleIP Limit
	// LinkIP and LinkEmail bound connecting Google to a signed-in account.
	LinkIP, LinkEmail Limit
	// RefreshSession bounds the refresh tokens one session can be issued.
	RefreshSession Limit
	// VerificationMail, ResetMail and UnverifiedResetMail cap what the server
	// sends in total. They are counted apart so that sign-ups, and resets of
	// addresses nobody has proved to own, cannot use up what the resets of
	// verified accounts need.
	VerificationMail, ResetMail, UnverifiedResetMail Limit
}

// MaxLimitWindow is how long a counter has to be kept: longer than that, no
// window it belongs to can still be open.
const MaxLimitWindow = time.Hour

// DefaultLimits are the production limits.
func DefaultLimits() Limits {
	per := func(n int, w time.Duration) Limit { return Limit{Max: n, Window: w} }
	const quarter = 15 * time.Minute
	return Limits{
		SignupIP: per(10, time.Hour), SignupEmail: per(5, time.Hour),
		LoginIP: per(30, quarter), LoginEmail: per(10, quarter),
		ForgotIP: per(10, time.Hour), ForgotEmail: per(3, time.Hour),
		ResendIP: per(10, time.Hour), ResendEmail: per(3, time.Hour),
		DeleteIP: per(20, quarter), DeleteEmail: per(5, quarter),
		RefreshIP: per(120, quarter),
		LogoutIP:  per(120, quarter),
		ResetIP:   per(20, time.Hour),
		VerifyIP:  per(30, time.Hour), VerifyEmail: per(10, time.Hour),
		GoogleNonceIP: per(60, quarter), GoogleIP: per(30, quarter),
		LinkIP: per(20, quarter), LinkEmail: per(5, quarter),
		RefreshSession:      per(30, quarter),
		VerificationMail:    per(100, time.Hour),
		ResetMail:           per(100, time.Hour),
		UnverifiedResetMail: per(50, time.Hour),
	}
}
