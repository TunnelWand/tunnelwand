package usecase

import (
	"context"
	"time"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

// emailLink puts the token in the URL fragment, which browsers do not send to
// any server, so it stays out of access logs and Referer headers.
func (s *Service) emailLink(page, token string) string {
	return s.publicURL + "/" + page + "#token=" + token
}

func (s *Service) newEmailToken(ctx context.Context, userID string, purpose domain.TokenPurpose, ttl time.Duration) (string, error) {
	token, err := randomToken()
	if err != nil {
		return "", err
	}
	now := s.now()
	return token, s.issueEmailToken(ctx, userID, purpose, tokenHash(token), now, now.Add(ttl))
}

// issueEmailToken stores a token, voiding any earlier one for the same purpose.
func (s *Service) issueEmailToken(ctx context.Context, userID string, purpose domain.TokenPurpose, hash []byte, now, expires time.Time) error {
	return s.repo.InTx(ctx, func(tx Tx) error {
		// Serialises issuing for one user, and finds a deleted account.
		if err := tx.LockUser(ctx, userID); err != nil {
			return err
		}
		if err := tx.DeleteEmailTokens(ctx, userID, purpose); err != nil {
			return err
		}
		return tx.InsertEmailToken(ctx, userID, purpose, hash, now, expires)
	})
}

func consumeEmailToken(ctx context.Context, tx Tx, purpose domain.TokenPurpose, hash []byte, now time.Time) error {
	consumed, err := tx.ConsumeEmailToken(ctx, purpose, hash, now)
	if err == nil && !consumed {
		return domain.ErrInvalidEmailToken
	}
	return err
}
