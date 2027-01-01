package usecase

import (
	"context"
	"errors"
	"time"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

// googleNonceTTL is how long a person has to finish signing in with Google. It
// also bounds the age of the sign-in that confirms an account deletion.
const googleNonceTTL = 10 * time.Minute

// StartGoogleSignIn hands out a nonce for one Google sign-in on platform.
func (s *Service) StartGoogleSignIn(ctx context.Context, platform string, ipKeys []string) (*domain.GoogleChallenge, error) {
	if err := s.allowIP(ctx, "google-nonce:ip", ipKeys, s.limits.GoogleNonceIP); err != nil {
		return nil, err
	}
	platform, err := domain.NormalizePlatform(platform)
	if err != nil {
		return nil, err
	}
	clientID := s.google.ClientID(platform)
	if clientID == "" {
		return nil, domain.ErrGoogleNotConfigured
	}
	nonce, err := randomToken()
	if err != nil {
		return nil, err
	}
	if err := s.repo.InsertNonce(ctx, tokenHash(nonce), s.now().Add(googleNonceTTL)); err != nil {
		return nil, err
	}
	return &domain.GoogleChallenge{Nonce: nonce, ClientID: clientID, ExpiresIn: int64(googleNonceTTL.Seconds())}, nil
}

// googleIdentify verifies a proof and uses up its nonce, so that neither the ID
// token nor the code behind it can be presented a second time.
func (s *Service) googleIdentify(ctx context.Context, proof domain.GoogleProof) (domain.GoogleIdentity, error) {
	if len(proof.Nonce) > 128 {
		return domain.GoogleIdentity{}, domain.ErrGoogleToken
	}
	id, err := s.google.Identify(ctx, proof)
	if err != nil {
		return domain.GoogleIdentity{}, err
	}
	issued, err := s.repo.ConsumeNonce(ctx, tokenHash(proof.Nonce), s.now())
	if err != nil {
		return domain.GoogleIdentity{}, err
	}
	if !issued {
		return domain.GoogleIdentity{}, domain.ErrGoogleToken
	}
	if !id.EmailVerified {
		return domain.GoogleIdentity{}, domain.ErrGoogleEmail
	}
	return id, nil
}

// SignInWithGoogle signs in the account of the proven Google subject, linking
// or creating one if there is none.
func (s *Service) SignInWithGoogle(ctx context.Context, proof domain.GoogleProof, platform, ip string, ipKeys []string) (*domain.Credentials, error) {
	if err := s.allowIP(ctx, "google:ip", ipKeys, s.limits.GoogleIP); err != nil {
		return nil, err
	}
	platform, err := domain.NormalizePlatform(platform)
	if err != nil {
		return nil, err
	}
	id, err := s.googleIdentify(ctx, proof)
	if err != nil {
		return nil, err
	}
	refresh, err := randomToken()
	if err != nil {
		return nil, err
	}
	// Retried when the account changes underneath, such as two first sign-ins
	// at the same moment.
	for range 3 {
		u, sessionID, change, err := s.googleSession(ctx, id, platform, ip, tokenHash(refresh))
		if errors.Is(err, domain.ErrAccountChanged) || errors.Is(err, domain.ErrEmailTaken) || errors.Is(err, domain.ErrUsernameTaken) {
			continue
		}
		if err != nil {
			return nil, err
		}
		s.queueGoogleNotice(ctx, u.ID, u.Email, change)
		creds := s.credentials(u, sessionID, platform, refresh)
		creds.Notice = change.notice()
		return creds, nil
	}
	return nil, errors.New("google sign-in: the account kept changing")
}
