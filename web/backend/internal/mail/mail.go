// Package mail sends plain-text email over SMTP.
package mail

import (
	"context"
	"crypto/rand"
	"crypto/tls"
	"encoding/hex"
	"errors"
	"fmt"
	"log/slog"
	"net"
	"net/mail"
	"net/smtp"
	"net/textproto"
	"regexp"
	"strconv"
	"strings"
	"time"

	"tunnelwand-backend/internal/config"
)

// Message is a plain-text email to one recipient.
type Message struct {
	To      string
	Subject string
	Body    string
}

// Mailer delivers a message.
type Mailer interface {
	Send(ctx context.Context, msg Message) error
}

const sendTimeout = 30 * time.Second

// SMTP sends through the server named in the configuration. It uses implicit
// TLS when UseTLS is set and STARTTLS otherwise. Without either it refuses to
// send, unless the server is on this machine or AllowInsecure is set.
type SMTP struct {
	cfg config.SMTPConfig
	// tlsConfig is nil outside tests.
	tlsConfig *tls.Config
}

// NewSMTP returns a Mailer for cfg.
func NewSMTP(cfg config.SMTPConfig) *SMTP {
	return &SMTP{cfg: cfg}
}

// Send delivers msg. Its errors carry no text written by the server.
func (s *SMTP) Send(ctx context.Context, msg Message) error {
	return withoutReplyText(s.send(ctx, msg))
}

// enhancedCode is the status code of RFC 3463 at the start of a reply.
var enhancedCode = regexp.MustCompile(`^[245]\.[0-9]{1,3}\.[0-9]{1,3}`)

// withoutReplyText reduces an SMTP failure to its status codes. Servers quote
// the recipient in their replies ("550 <user@x>: Recipient address rejected"),
// and errors are logged, where the address would outlive the account.
func withoutReplyText(err error) error {
	var reply *textproto.Error
	if errors.As(err, &reply) {
		status := fmt.Sprintf("%d %s", reply.Code, enhancedCode.FindString(reply.Msg))
		return errors.New("SMTP server replied " + strings.TrimSpace(status))
	}
	var malformed textproto.ProtocolError
	if errors.As(err, &malformed) {
		return errors.New("SMTP server sent a malformed reply")
	}
	return err
}

func (s *SMTP) send(ctx context.Context, msg Message) error {
	from, err := mail.ParseAddress(s.cfg.From)
	if err != nil {
		return fmt.Errorf("SMTP_FROM: %w", err)
	}
	if strings.ContainsAny(msg.To+msg.Subject, "\r\n") {
		return errors.New("line break in recipient or subject")
	}

	ctx, cancel := context.WithTimeout(ctx, sendTimeout)
	defer cancel()

	conn, err := (&net.Dialer{}).DialContext(ctx, "tcp", net.JoinHostPort(s.cfg.Host, strconv.Itoa(s.cfg.Port)))
	if err != nil {
		return err
	}
	defer conn.Close()
	if deadline, ok := ctx.Deadline(); ok {
		if err := conn.SetDeadline(deadline); err != nil {
			return err
		}
	}

	tlsConfig := s.tlsConfig
	if tlsConfig == nil {
		tlsConfig = &tls.Config{ServerName: s.cfg.Host, MinVersion: tls.VersionTLS12}
	}
	if s.cfg.UseTLS {
		conn = tls.Client(conn, tlsConfig)
	}

	client, err := smtp.NewClient(conn, s.cfg.Host)
	if err != nil {
		return err
	}
	defer client.Close()

	if !s.cfg.UseTLS {
		if ok, _ := client.Extension("STARTTLS"); ok {
			if err := client.StartTLS(tlsConfig); err != nil {
				return err
			}
		} else if !s.cfg.AllowInsecure && !isLoopback(s.cfg.Host) {
			return errors.New("SMTP server offers no STARTTLS; refusing to send in clear text")
		}
	}
	if s.cfg.Username != "" {
		if err := client.Auth(smtp.PlainAuth("", s.cfg.Username, s.cfg.Password, s.cfg.Host)); err != nil {
			return err
		}
	}

	if err := client.Mail(from.Address); err != nil {
		return err
	}
	if err := client.Rcpt(msg.To); err != nil {
		return err
	}
	w, err := client.Data()
	if err != nil {
		return err
	}
	data, err := render(from, msg, time.Now())
	if err != nil {
		return err
	}
	if _, err := w.Write(data); err != nil {
		return err
	}
	if err := w.Close(); err != nil {
		return err
	}
	// The server has taken the message. Reporting a failure to say goodbye
	// would claim it was not sent.
	if err := client.Quit(); err != nil {
		slog.Warn("SMTP QUIT failed after the message was accepted", "error", withoutReplyText(err))
	}
	return nil
}

func render(from *mail.Address, msg Message, now time.Time) ([]byte, error) {
	id := make([]byte, 16)
	if _, err := rand.Read(id); err != nil {
		return nil, err
	}
	domain := from.Address[strings.LastIndex(from.Address, "@")+1:]

	var b strings.Builder
	fmt.Fprintf(&b, "From: %s\r\n", from.String())
	fmt.Fprintf(&b, "To: %s\r\n", (&mail.Address{Address: msg.To}).String())
	fmt.Fprintf(&b, "Subject: %s\r\n", msg.Subject)
	fmt.Fprintf(&b, "Date: %s\r\n", now.UTC().Format(time.RFC1123Z))
	fmt.Fprintf(&b, "Message-ID: <%s@%s>\r\n", hex.EncodeToString(id), domain)
	b.WriteString("MIME-Version: 1.0\r\n")
	b.WriteString("Content-Type: text/plain; charset=utf-8\r\n")
	b.WriteString("Content-Transfer-Encoding: 8bit\r\n\r\n")
	b.WriteString(strings.ReplaceAll(msg.Body, "\n", "\r\n"))
	return []byte(b.String()), nil
}

func isLoopback(host string) bool {
	if strings.EqualFold(host, "localhost") {
		return true
	}
	ip := net.ParseIP(host)
	return ip != nil && ip.IsLoopback()
}
