// Package waitlist is the website's beta waiting list: visitors add themselves,
// and nothing in the API reads the list back. It is laid out like auth:
//
//	domain            the sign-up and its rules
//	usecase           adding a sign-up, and the interfaces that needs
//	adapter/httpapi   the route and its request JSON
//	adapter/postgres  usecase.Repository
//
// It takes the error types, limits and email rule from auth's domain. Rate
// limits are counted in the same table as auth's, whose purge removes them.
package waitlist
