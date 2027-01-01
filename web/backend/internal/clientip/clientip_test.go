package clientip

import (
	"slices"
	"testing"
)

func TestResolve(t *testing.T) {
	cases := []struct {
		name, trusted, remote, want string
		header                      []string
	}{
		{name: "direct client", remote: "203.0.113.5:4000", want: "203.0.113.5"},
		{name: "header ignored from untrusted peer", remote: "203.0.113.5:4000", header: []string{"1.2.3.4"}, want: "203.0.113.5"},
		{name: "header ignored from peer outside list", trusted: "10.0.0.0/8", remote: "203.0.113.5:4000", header: []string{"1.2.3.4"}, want: "203.0.113.5"},
		{name: "behind proxy", trusted: "10.0.0.0/8", remote: "10.0.0.1:4000", header: []string{"198.51.100.1"}, want: "198.51.100.1"},
		{name: "spoofed prefix through proxy", trusted: "10.0.0.0/8", remote: "10.0.0.1:4000", header: []string{"1.2.3.4, 198.51.100.1"}, want: "198.51.100.1"},
		{name: "two proxies, two header lines", trusted: "10.0.0.0/8", remote: "10.0.0.1:4000", header: []string{"198.51.100.1", "10.0.0.2"}, want: "198.51.100.1"},
		{name: "garbage stops the walk", trusted: "10.0.0.0/8", remote: "10.0.0.1:4000", header: []string{"198.51.100.1, junk"}, want: "10.0.0.1"},
		{name: "proxy appends the port", trusted: "10.0.0.0/8", remote: "10.0.0.1:4000", header: []string{"203.0.113.5:4411"}, want: "203.0.113.5"},
		{name: "ipv6 with port", trusted: "10.0.0.0/8", remote: "10.0.0.1:4000", header: []string{"[2001:db8::1]:4411"}, want: "2001:db8::1"},
		{name: "bracketed ipv6", trusted: "10.0.0.0/8", remote: "10.0.0.1:4000", header: []string{"[2001:db8::1]"}, want: "2001:db8::1"},
		{name: "trusted hop with port is skipped", trusted: "10.0.0.0/8", remote: "10.0.0.1:4000", header: []string{"203.0.113.5:1, 10.0.0.2:2"}, want: "203.0.113.5"},
		{name: "spoofed prefix before hop with port", trusted: "10.0.0.0/8", remote: "10.0.0.1:4000", header: []string{"1.2.3.4, 203.0.113.5:4411"}, want: "203.0.113.5"},
		{name: "ipv4 mapped peer", trusted: "10.0.0.1", remote: "[::ffff:10.0.0.1]:4000", header: []string{"198.51.100.1"}, want: "198.51.100.1"},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			trusted, err := Parse(tc.trusted)
			if err != nil {
				t.Fatal(err)
			}
			if got := trusted.Resolve(tc.remote, tc.header); got != tc.want {
				t.Errorf("Resolve = %q, want %q", got, tc.want)
			}
		})
	}
}

func TestFromSetting(t *testing.T) {
	for _, bad := range []string{"", " , ", "0.0.0.0/0", "::/0", "proxy.local"} {
		if _, err := FromSetting(bad, true); err == nil {
			t.Errorf("FromSetting(%q, required) accepted", bad)
		}
	}
	for _, good := range []string{"none", "NONE", "10.0.0.1", "10.0.0.0/8, ::1"} {
		if _, err := FromSetting(good, true); err != nil {
			t.Errorf("FromSetting(%q): %v", good, err)
		}
	}
}

func TestRateLimitKeys(t *testing.T) {
	for ip, want := range map[string][]string{
		"203.0.113.5":          {"203.0.113.5"},
		"2001:db8:1:2::1":      {"2001:db8:1:2::/64", "2001:db8:1::/48"},
		"2001:db8:1:2:ffff::9": {"2001:db8:1:2::/64", "2001:db8:1::/48"},
		"2001:db8:1:3::1":      {"2001:db8:1:3::/64", "2001:db8:1::/48"},
		"":                     {""},
	} {
		if got := RateLimitKeys(ip); !slices.Equal(got, want) {
			t.Errorf("RateLimitKeys(%q) = %v, want %v", ip, got, want)
		}
	}
}
