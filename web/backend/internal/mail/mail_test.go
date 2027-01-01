package mail

import (
	"bufio"
	"context"
	"net"
	"net/textproto"
	"strings"
	"testing"

	"tunnelwand-backend/internal/config"
)

// fakeSMTP accepts one session, without STARTTLS, and reports what it was sent.
func fakeSMTP(t *testing.T) (port int, got chan string) {
	t.Helper()
	return fakeSMTPQuitting(t, "221 bye")
}

// fakeSMTPQuitting answers QUIT with quit.
func fakeSMTPQuitting(t *testing.T, quit string) (port int, got chan string) {
	t.Helper()
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { ln.Close() })
	got = make(chan string, 1)

	go func() {
		conn, err := ln.Accept()
		if err != nil {
			return
		}
		defer conn.Close()
		r := textproto.NewReader(bufio.NewReader(conn))
		var transcript strings.Builder
		reply := func(s string) { _, _ = conn.Write([]byte(s + "\r\n")) }
		reply("220 fake")
		for {
			line, err := r.ReadLine()
			if err != nil {
				break
			}
			transcript.WriteString(line + "\n")
			switch {
			case strings.HasPrefix(line, "EHLO"), strings.HasPrefix(line, "HELO"):
				reply("250 fake")
			case line == "DATA":
				reply("354 go")
				body, err := r.ReadDotLines()
				if err != nil {
					return
				}
				transcript.WriteString(strings.Join(body, "\n") + "\n")
				reply("250 queued")
			case line == "QUIT":
				reply(quit)
				got <- transcript.String()
				return
			default:
				reply("250 ok")
			}
		}
		got <- transcript.String()
	}()
	return ln.Addr().(*net.TCPAddr).Port, got
}

func TestSMTPSend(t *testing.T) {
	port, got := fakeSMTP(t)
	m := NewSMTP(config.SMTPConfig{Host: "127.0.0.1", Port: port, From: "TunnelWand <noreply@example.com>"})

	err := m.Send(context.Background(), Message{To: "user@example.com", Subject: "Hello", Body: "line one\n.starts with a dot\n"})
	if err != nil {
		t.Fatal(err)
	}
	transcript := <-got
	for _, want := range []string{
		"MAIL FROM:<noreply@example.com>",
		"RCPT TO:<user@example.com>",
		"Subject: Hello",
		"Content-Type: text/plain; charset=utf-8",
		"line one\n.starts with a dot",
	} {
		if !strings.Contains(transcript, want) {
			t.Errorf("transcript lacks %q:\n%s", want, transcript)
		}
	}
}

// An accepted message was sent, whatever happens to the goodbye.
func TestSMTPSendSucceedsWhenQuitFails(t *testing.T) {
	port, got := fakeSMTPQuitting(t, "421 closing")
	m := NewSMTP(config.SMTPConfig{Host: "127.0.0.1", Port: port, From: "noreply@example.com"})

	if err := m.Send(context.Background(), Message{To: "user@example.com", Subject: "s", Body: "b"}); err != nil {
		t.Errorf("Send = %v", err)
	}
	if !strings.Contains(<-got, "QUIT") {
		t.Error("the session was not ended")
	}
}

func TestSMTPRefusesClearTextToRemoteHost(t *testing.T) {
	port, _ := fakeSMTP(t)
	// 127.0.0.1 reached under a name that is not recognised as loopback. The
	// resolver maps "localhost." to this machine without being the literal
	// "localhost".
	m := NewSMTP(config.SMTPConfig{Host: "localhost.", Port: port, From: "noreply@example.com"})

	err := m.Send(context.Background(), Message{To: "user@example.com", Subject: "s", Body: "b"})
	if err == nil || !strings.Contains(err.Error(), "STARTTLS") {
		t.Fatalf("Send = %v, want a STARTTLS refusal", err)
	}
}

// Servers quote the recipient when they refuse it, and send errors are logged.
func TestSMTPErrorsOmitServerText(t *testing.T) {
	for name, tc := range map[string]struct{ reply, want string }{
		"refused":   {"550 5.1.1 <user@example.com>: Recipient address rejected", "SMTP server replied 550 5.1.1"},
		"no status": {"554 user unknown: user", "SMTP server replied 554"},
		"malformed": {"user@example.com?", "SMTP server sent a malformed reply"},
	} {
		t.Run(name, func(t *testing.T) {
			ln, err := net.Listen("tcp", "127.0.0.1:0")
			if err != nil {
				t.Fatal(err)
			}
			t.Cleanup(func() { ln.Close() })
			go func() {
				conn, err := ln.Accept()
				if err != nil {
					return
				}
				defer conn.Close()
				r := textproto.NewReader(bufio.NewReader(conn))
				reply := func(s string) { _, _ = conn.Write([]byte(s + "\r\n")) }
				reply("220 fake")
				for {
					line, err := r.ReadLine()
					if err != nil {
						return
					}
					if strings.HasPrefix(line, "RCPT") {
						reply(tc.reply)
					} else {
						reply("250 ok")
					}
				}
			}()
			port := ln.Addr().(*net.TCPAddr).Port
			m := NewSMTP(config.SMTPConfig{Host: "127.0.0.1", Port: port, From: "noreply@example.com"})

			err = m.Send(context.Background(), Message{To: "user@example.com", Subject: "s", Body: "b"})
			if err == nil || err.Error() != tc.want {
				t.Fatalf("Send = %q, want %q", err, tc.want)
			}
		})
	}
}

func TestSMTPRejectsHeaderInjection(t *testing.T) {
	m := NewSMTP(config.SMTPConfig{Host: "127.0.0.1", Port: 1, From: "noreply@example.com"})
	for _, msg := range []Message{
		{To: "a@example.com\r\nBcc: b@example.com", Subject: "s"},
		{To: "a@example.com", Subject: "s\nBcc: b@example.com"},
	} {
		if err := m.Send(context.Background(), msg); err == nil || !strings.Contains(err.Error(), "line break") {
			t.Errorf("Send(%q, %q) = %v", msg.To, msg.Subject, err)
		}
	}
}
