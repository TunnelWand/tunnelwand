package domain

// GoogleProof is what a client sends after signing in with Google: the nonce it
// was given and either an ID token or an authorization code.
type GoogleProof struct {
	Nonce string

	IDToken string

	Code         string
	CodeVerifier string
	RedirectURI  string
}

// GoogleChallenge starts a Google sign-in.
type GoogleChallenge struct {
	// Nonce must be put in the authorization request. It works once.
	Nonce string
	// ClientID is the Google client to sign in with.
	ClientID string
	// ExpiresIn is the life of Nonce in seconds.
	ExpiresIn int64
}

// GoogleIdentity is what a verified ID token says.
type GoogleIdentity struct {
	Subject string
	// Email is normalized.
	Email string
	// EmailVerified reports that Google says the address is verified. Nobody is
	// signed in on an identity without it.
	EmailVerified bool
	// Authoritative reports that Google itself runs the mailbox (Gmail or a
	// Workspace domain). For other addresses Google only checked, at some time
	// in the past, that the person could read them.
	Authoritative bool
}
