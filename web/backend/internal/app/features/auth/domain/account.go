package domain

// Account is a stored account. PasswordHash and GoogleSubject are empty when
// the account does not have that way of signing in; it has at least one.
type Account struct {
	ID            string
	Email         string
	Username      string
	PasswordHash  string
	GoogleSubject string
	Verified      bool
}

// Public is the account without its secrets.
func (a Account) Public() User {
	return User{ID: a.ID, Email: a.Email, Username: a.Username, EmailVerified: a.Verified}
}

// User is the account as its owner sees it.
type User struct {
	ID            string
	Email         string
	Username      string
	EmailVerified bool
}
