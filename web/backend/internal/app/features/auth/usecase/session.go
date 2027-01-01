package usecase

import (
	"context"
	"errors"
	"log/slog"

	"github.com/google/uuid"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

func (s *Service) credentials(u domain.Account, sessionID, platform, refresh string) *domain.Credentials {
	return &domain.Credentials{
		User:         u.Public(),
		Token:        s.tokens.Issue(u.ID, sessionID, u.Email, platform),
		RefreshToken: refresh,
		ExpiresIn:    int64(s.tokens.TTL().Seconds()),
	}
}

// Refresh exchanges a refresh token for a new pair. The old one stops working.
func (s *Service) Refresh(ctx context.Context, token, ip string, ipKeys []string) (*domain.Credentials, error) {
	if err := s.allowIP(ctx, "refresh:ip", ipKeys, s.limits.RefreshIP); err != nil {
		return nil, err
	}
	if token == "" {
		return nil, &domain.InputError{Message: "refresh_token is required"}
	}
	next, err := randomToken()
	if err != nil {
		return nil, err
	}
	now := s.now()
	sess, err := s.rotate(ctx, tokenHash(token), tokenHash(next), ip, now, now.Add(s.refreshTTL), s.limits.RefreshSession)
	if errors.Is(err, domain.ErrRefreshTokenReused) {
		slog.Warn("refresh token reused, session revoked", "user_id", sess.UserID, "session_id", sess.SessionID, "ip", ip)
	}
	if err != nil {
		return nil, err
	}
	return s.credentials(sess.Account, sess.SessionID, sess.Platform, next), nil
}

// Authenticate resolves an access token. It asks the database every time, so a
// revoked or deleted session stops working at once.
func (s *Service) Authenticate(ctx context.Context, accessToken string) (domain.Principal, error) {
	claims, err := s.tokens.Parse(accessToken)
	if err != nil {
		return domain.Principal{}, err
	}
	p, ok, err := s.repo.ActiveSession(ctx, claims.SessionID, claims.UserID, s.now())
	if err != nil {
		return domain.Principal{}, err
	}
	if !ok {
		return domain.Principal{}, domain.ErrUnauthenticated
	}
	return p, nil
}

// Logout ends the session named by the access token, the refresh token, or
// both. It needs at least one that identifies a session; an unknown refresh
// token is accepted, so that signing out twice is not an error.
func (s *Service) Logout(ctx context.Context, accessToken, refreshToken string, ipKeys []string) error {
	if err := s.allowIP(ctx, "logout:ip", ipKeys, s.limits.LogoutIP); err != nil {
		return err
	}
	done := false
	if accessToken != "" {
		switch p, err := s.Authenticate(ctx, accessToken); {
		case err == nil:
			if _, err := s.repo.RevokeSession(ctx, p.SessionID, p.UserID, s.now()); err != nil {
				return err
			}
			done = true
		case !errors.Is(err, domain.ErrUnauthenticated):
			return err
		}
	}
	if refreshToken != "" {
		if err := s.repo.RevokeByRefreshToken(ctx, tokenHash(refreshToken), s.now()); err != nil {
			return err
		}
		done = true
	}
	if !done {
		return domain.ErrUnauthenticated
	}
	return nil
}

// Sessions lists the caller's signed-in devices.
func (s *Service) Sessions(ctx context.Context, p domain.Principal) ([]domain.Session, error) {
	list, err := s.repo.Sessions(ctx, p.UserID, s.now())
	if err != nil {
		return nil, err
	}
	for i := range list {
		list[i].Current = list[i].ID == p.SessionID
	}
	return list, nil
}

// RevokeSession ends one of the caller's sessions.
func (s *Service) RevokeSession(ctx context.Context, p domain.Principal, sessionID string) error {
	id, err := uuid.Parse(sessionID)
	if err != nil {
		return domain.ErrSessionNotFound
	}
	ok, err := s.repo.RevokeSession(ctx, id.String(), p.UserID, s.now())
	if err != nil {
		return err
	}
	if !ok {
		return domain.ErrSessionNotFound
	}
	return nil
}
