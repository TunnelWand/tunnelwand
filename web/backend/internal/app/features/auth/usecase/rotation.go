package usecase

import (
	"context"
	"time"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

type rotatedSession struct {
	SessionID string
	UserID    string
	Platform  string
	// Account is the session's owner, set only when the token was replaced.
	Account domain.Account
}

// rotate replaces the refresh token oldHash with newHash. Presenting a token
// that was already rotated away means two parties hold it, so the whole session
// is revoked and domain.ErrRefreshTokenReused returned. A session that has been
// issued limit.Max tokens within limit.Window gets a *domain.RateLimitError and
// keeps its token. So does one whose rotation fails for any other reason: the
// account is read in the same transaction, so that no failure can use up a
// token without handing out its successor.
func (s *Service) rotate(ctx context.Context, oldHash, newHash []byte, ip string, now, expires time.Time, limit domain.Limit) (rotatedSession, error) {
	var out rotatedSession
	reused := false
	err := s.repo.InTx(ctx, func(tx Tx) error {
		sessionID, found, err := tx.RefreshTokenSession(ctx, oldHash)
		if err != nil {
			return err
		}
		if !found {
			return domain.ErrInvalidRefreshToken
		}
		out.SessionID = sessionID

		var live bool
		out.UserID, out.Platform, live, err = tx.LockSession(ctx, out.SessionID, now)
		if err != nil {
			return err
		}
		if !live {
			return domain.ErrInvalidRefreshToken
		}

		unused, err := tx.UseRefreshToken(ctx, oldHash, now)
		if err != nil {
			return err
		}
		if !unused {
			// Commit the revocation; the error is returned afterwards.
			reused = true
			return tx.RevokeSessionByID(ctx, out.SessionID, now)
		}

		// Counted only for an unused token, so that reuse is always detected.
		// The session row is locked, so concurrent refreshes cannot all pass.
		issued, oldest, err := tx.RefreshTokensSince(ctx, out.SessionID, now.Add(-limit.Window))
		if err != nil {
			return err
		}
		if issued >= limit.Max {
			return &domain.RateLimitError{RetryAfter: max(oldest.Add(limit.Window).Sub(now), time.Second)}
		}

		if err := tx.InsertRefreshToken(ctx, out.SessionID, newHash, now); err != nil {
			return err
		}
		if err := tx.RenewSession(ctx, out.SessionID, ip, now, expires); err != nil {
			return err
		}
		out.Account, found, err = tx.UserByID(ctx, out.UserID)
		if err == nil && !found {
			return domain.ErrInvalidRefreshToken
		}
		return err
	})
	if err == nil && reused {
		return out, domain.ErrRefreshTokenReused
	}
	return out, err
}
