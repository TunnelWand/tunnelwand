// Package clientip resolves the end user's IP address, believing
// X-Forwarded-For only when it comes from a configured trusted proxy.
package clientip

import (
	"fmt"
	"net"
	"net/netip"
	"strings"

	"github.com/cloudwego/hertz/pkg/app"
)

// forwardedForHeader is the only forwarding header that is read.
const forwardedForHeader = "X-Forwarded-For"

// none is the TRUSTED_PROXIES value that declares there is no proxy: clients
// connect directly, so every X-Forwarded-For header is ignored.
const none = "none"

// TrustedProxies lists the networks whose X-Forwarded-For header is believed.
// The zero value trusts nobody.
type TrustedProxies []netip.Prefix

// FromSetting parses the value of TRUSTED_PROXIES. With required set it must be
// given, as a list or as "none": behind a proxy that is not listed, every user
// counts as the proxy's address and shares its rate limits.
func FromSetting(value string, required bool) (TrustedProxies, error) {
	value = strings.TrimSpace(value)
	if strings.EqualFold(value, none) {
		return nil, nil
	}
	if required && strings.Trim(value, ", \t") == "" {
		return nil, fmt.Errorf("TRUSTED_PROXIES must be set outside development: list the reverse proxies "+
			"in front of this server, or %q if clients connect directly", none)
	}
	trusted, err := Parse(value)
	if err != nil {
		return nil, fmt.Errorf("TRUSTED_PROXIES: %w", err)
	}
	return trusted, nil
}

// Parse reads a comma-separated list of IP addresses and CIDR blocks.
func Parse(list string) (TrustedProxies, error) {
	var trusted TrustedProxies
	for _, item := range strings.Split(list, ",") {
		item = strings.TrimSpace(item)
		if item == "" {
			continue
		}
		var prefix netip.Prefix
		if addr, err := netip.ParseAddr(item); err == nil {
			addr = addr.Unmap().WithZone("")
			prefix = netip.PrefixFrom(addr, addr.BitLen())
		} else if prefix, err = netip.ParsePrefix(item); err != nil {
			return nil, fmt.Errorf("trusted proxy %q is not an IP address or CIDR block", item)
		}
		// A /0 would let every client choose its own address.
		if prefix.Bits() == 0 {
			return nil, fmt.Errorf("trusted proxy %q trusts every address", item)
		}
		trusted = append(trusted, prefix.Masked())
	}
	return trusted, nil
}

func (t TrustedProxies) contains(addr netip.Addr) bool {
	for _, prefix := range t {
		if prefix.Contains(addr) {
			return true
		}
	}
	return false
}

// Resolve returns the client IP, without a port, for a request received from
// remoteAddr that carried the given X-Forwarded-For header lines.
//
// Unless remoteAddr is a trusted proxy the header is ignored. Otherwise it is
// read from the right, skipping trusted proxies: the first other address is the
// client. Entries further left were supplied by the client and prove nothing.
func (t TrustedProxies) Resolve(remoteAddr string, forwardedFor []string) string {
	host := remoteAddr
	if h, _, err := net.SplitHostPort(remoteAddr); err == nil {
		host = h
	}
	client, ok := parseAddr(host)
	if !ok {
		return host
	}
	if !t.contains(client) {
		return client.String()
	}

	var hops []string
	for _, line := range forwardedFor {
		hops = append(hops, strings.Split(line, ",")...)
	}
	for i := len(hops) - 1; i >= 0; i-- {
		hop, ok := parseHop(strings.TrimSpace(hops[i]))
		if !ok {
			break
		}
		client = hop
		if !t.contains(hop) {
			break
		}
	}
	return client.String()
}

// FromRequest resolves the client IP of a Hertz request. It has the signature
// Hertz expects of SetClientIPFunc.
func (t TrustedProxies) FromRequest(c *app.RequestContext) string {
	return t.Resolve(c.RemoteAddr().String(), c.Request.Header.GetAll(forwardedForHeader))
}

// ipv6Prefixes are the networks an IPv6 client is counted in, narrowest first.
// One host usually holds a whole /64, and a /48 is easy to obtain, which gives
// its holder 65,536 of those.
var ipv6Prefixes = []int{64, 48}

// RateLimitKeys returns the rate-limit buckets for a client IP, narrowest
// first: the address itself for IPv4, and the /64 and /48 networks for IPv6.
func RateLimitKeys(ip string) []string {
	addr, ok := parseAddr(ip)
	if !ok || addr.Is4() {
		return []string{ip}
	}
	keys := make([]string, 0, len(ipv6Prefixes))
	for _, bits := range ipv6Prefixes {
		prefix, err := addr.Prefix(bits)
		if err != nil {
			return []string{ip}
		}
		keys = append(keys, prefix.String())
	}
	return keys
}

// parseHop reads one X-Forwarded-For entry. Some proxies (Azure Application
// Gateway, IIS ARR) append the client's port, and some bracket IPv6.
func parseHop(s string) (netip.Addr, bool) {
	if addrPort, err := netip.ParseAddrPort(s); err == nil {
		s = addrPort.Addr().String()
	} else if inner, ok := strings.CutPrefix(s, "["); ok {
		if inner, ok = strings.CutSuffix(inner, "]"); ok {
			s = inner
		}
	}
	return parseAddr(s)
}

func parseAddr(s string) (netip.Addr, bool) {
	addr, err := netip.ParseAddr(s)
	if err != nil {
		return netip.Addr{}, false
	}
	return addr.Unmap().WithZone(""), true
}
