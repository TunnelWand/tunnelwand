// Package auth is the account feature: sign-up, sign-in with a password or
// Google, sessions, email verification, password reset and account deletion.
// It is laid out as Clean Architecture, and dependencies point inward:
//
//	domain            entities, rules and errors; standard library only
//	usecase           what the application does, and the interfaces it needs
//	adapter/httpapi   delivery: routes, request and response JSON, emailed-link pages
//	adapter/postgres  usecase.Repository
//	adapter/security  usecase.PasswordHasher and usecase.TokenIssuer
//	adapter/google    usecase.GoogleVerifier
//
// internal/app is the composition root that wires them together.
package auth
