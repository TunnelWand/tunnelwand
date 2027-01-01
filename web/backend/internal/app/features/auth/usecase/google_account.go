package usecase

import (
	"context"
	"crypto/rand"
	"encoding/hex"
	"log/slog"
	"strings"
	"time"

	"github.com/google/uuid"

	"tunnelwand-backend/internal/app/features/auth/domain"
)

// googleSession decides which account a Google identity gets and starts a
// session for it.
//
// The subject alone identifies a returning user. An address is only used the
// first time, and only lets somebody into an existing account if Google runs
// that mailbox:
//
//   - the account has proved the address too: Google is linked to it;
//   - the account never proved it (anybody may have signed up with it): it is
//     deleted, with its password and sessions, and a new one is made.
//
// A new account for any other address is not verified: Google checked it once,
// and it may have another holder by now.
func (s *Service) googleSession(ctx context.Context, id domain.GoogleIdentity, platform, ip string, refreshHash []byte) (domain.Account, string, googleChange, error) {
	change := googleNoChange
	u, found, err := s.repo.UserByGoogleSubject(ctx, id.Subject)
	if err != nil {
		return u, "", change, err
	}
	// What to do with the account in the same transaction as the new session.
	var prepare func(Tx, time.Time) error
	var squatted string

	if found {
		subjectUnchanged := u.ID
		prepare = func(tx Tx, _ time.Time) error {
			return expectRow(tx.GoogleSubjectUnchanged(ctx, subjectUnchanged, id.Subject, LockShare))
		}
	} else {
		existing, taken, err := s.repo.UserByEmail(ctx, id.Email)
		if err != nil {
			return u, "", change, err
		}
		switch {
		case taken && existing.GoogleSubject == id.Subject:
			// Made or linked since the lookup by subject.
			return u, "", change, domain.ErrAccountChanged
		case taken && (!id.Authoritative || (existing.Verified && existing.GoogleSubject != "")):
			return u, "", change, domain.ErrGoogleLink
		case taken && existing.Verified:
			u, change = existing, googleLinked
			prepare = func(tx Tx, now time.Time) error {
				return expectRow(tx.LinkVerifiedGoogle(ctx, existing.ID, id.Subject, now))
			}
		default:
			username, err := googleUsername(id.Email)
			if err != nil {
				return u, "", change, err
			}
			u = domain.Account{ID: uuid.NewString(), Email: id.Email, Username: username, GoogleSubject: id.Subject,
				Verified: id.Authoritative}
			if taken {
				squatted, change = existing.ID, googleReplaced
			} else if !id.Authoritative {
				change = googleUnproven
			}
			prepare = func(tx Tx, now time.Time) error {
				if squatted != "" {
					if err := expectRow(tx.DeleteUnverifiedUser(ctx, squatted)); err != nil {
						return err
					}
				}
				return tx.InsertUser(ctx, u, now)
			}
		}
	}

	now := s.now()
	var sessionID string
	err = s.repo.InTx(ctx, func(tx Tx) error {
		if err := prepare(tx, now); err != nil {
			return err
		}
		sessionID, err = tx.InsertSession(ctx, u.ID, platform, ip, refreshHash, now, now.Add(s.refreshTTL))
		return err
	})
	if err == nil && squatted != "" {
		slog.Warn("unverified account replaced by the Google owner of its address",
			"removed_user_id", squatted, "user_id", u.ID)
	}
	if err != nil {
		change = googleNoChange
	}
	return u, sessionID, change, err
}

// googleUsername makes a username from the address, with a random end so that
// it is free.
func googleUsername(email string) (string, error) {
	local, _, _ := strings.Cut(email, "@")
	base := strings.Map(func(r rune) rune {
		if r == '_' || ('a' <= r && r <= 'z') || ('0' <= r && r <= '9') {
			return r
		}
		return -1
	}, local)
	if base == "" {
		base = "user"
	}
	base = base[:min(len(base), 23)]
	suffix := make([]byte, 4)
	if _, err := rand.Read(suffix); err != nil {
		return "", err
	}
	return base + "_" + hex.EncodeToString(suffix), nil
}

// expectRow turns a transaction step that found no row into
// domain.ErrAccountChanged.
func expectRow(found bool, err error) error {
	if err == nil && !found {
		return domain.ErrAccountChanged
	}
	return err
}
