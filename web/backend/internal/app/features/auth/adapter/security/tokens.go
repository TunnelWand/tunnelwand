package security

import (
	"time"

	"aidanwoods.dev/go-paseto"
	"github.com/google/uuid"

	"tunnelwand-backend/internal/app/features/auth/domain"
	"tunnelwand-backend/internal/app/features/auth/usecase"
)

const (
	tokenIssuer   = "tunnelwand"
	tokenAudience = "tunnelwand-account"
)

// AccessTokens issues and checks PASETO v4.local access tokens. A valid token
// is not enough to be authenticated: its session must also still be live.
type AccessTokens struct {
	key paseto.V4SymmetricKey
	ttl time.Duration
	now func() time.Time
}

var _ usecase.TokenIssuer = (*AccessTokens)(nil)

// NewAccessTokens returns an issuer of tokens that live for ttl.
func NewAccessTokens(key []byte, ttl time.Duration, now usecase.Clock) (*AccessTokens, error) {
	k, err := paseto.V4SymmetricKeyFromBytes(key)
	if err != nil {
		return nil, err
	}
	return &AccessTokens{key: k, ttl: ttl, now: now}, nil
}

// TTL is the life of an issued token.
func (a *AccessTokens) TTL() time.Duration { return a.ttl }

// Issue makes a token for a session.
func (a *AccessTokens) Issue(userID, sessionID, email, platform string) string {
	now := a.now()
	t := paseto.NewToken()
	t.SetIssuer(tokenIssuer)
	t.SetAudience(tokenAudience)
	t.SetSubject(userID)
	t.SetJti(uuid.NewString())
	t.SetIssuedAt(now)
	t.SetNotBefore(now)
	t.SetExpiration(now.Add(a.ttl))
	t.SetString("sid", sessionID)
	t.SetString("user_id", userID)
	t.SetString("email", email)
	t.SetString("platform", platform)
	return t.V4Encrypt(a.key, nil)
}

// Parse checks a token and returns what it was issued for.
func (a *AccessTokens) Parse(token string) (domain.AccessClaims, error) {
	parser := paseto.NewParserWithoutExpiryCheck()
	parser.AddRule(paseto.IssuedBy(tokenIssuer), paseto.ForAudience(tokenAudience), paseto.ValidAt(a.now()))
	t, err := parser.ParseV4Local(a.key, token, nil)
	if err != nil {
		return domain.AccessClaims{}, domain.ErrUnauthenticated
	}
	userID, err := t.GetSubject()
	if err != nil || uuid.Validate(userID) != nil {
		return domain.AccessClaims{}, domain.ErrUnauthenticated
	}
	sessionID, err := t.GetString("sid")
	if err != nil || uuid.Validate(sessionID) != nil {
		return domain.AccessClaims{}, domain.ErrUnauthenticated
	}
	return domain.AccessClaims{UserID: userID, SessionID: sessionID}, nil
}
