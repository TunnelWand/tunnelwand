use crate::features::settings::domain::PortCheckResult;
use std::net::IpAddr;
use std::time::Duration;

/// The address to give phones: one on the home network, which is not
/// necessarily the one this computer reaches the internet through (a VPN or a
/// tethered phone takes that over).
pub fn get_local_ip() -> String {
    local_ip_address::list_afinet_netifas()
        .ok()
        .and_then(|interfaces| home_network_address(&interfaces))
        .or_else(|| local_ip_address::local_ip().ok())
        .map(|ip| ip.to_string())
        .unwrap_or_else(|| "127.0.0.1".into())
}

/// Interfaces a phone on the same Wi-Fi can't reach: containers, VMs and VPNs.
const VIRTUAL_INTERFACES: [&str; 14] = [
    "lo", "docker", "br-", "veth", "virbr", "vethernet", "virtualbox", "vmware", "tun", "tap",
    "wg", "tailscale", "cloudflarewarp", "zt",
];

/// Home routers mostly hand out 192.168.x.x, so it ranks above the other
/// private ranges, which VPNs and tethering also use.
fn home_network_address(interfaces: &[(String, IpAddr)]) -> Option<IpAddr> {
    interfaces
        .iter()
        .filter(|(name, _)| {
            let name = name.to_ascii_lowercase();
            !VIRTUAL_INTERFACES.iter().any(|prefix| name.starts_with(prefix))
        })
        .filter_map(|(_, ip)| match ip {
            IpAddr::V4(v4) if v4.is_private() => Some((
                match v4.octets()[0] {
                    192 => 0,
                    10 => 1,
                    _ => 2,
                },
                *ip,
            )),
            _ => None,
        })
        .min_by_key(|(rank, _)| *rank)
        .map(|(_, ip)| ip)
}

/// Check if a port is available by attempting to bind
pub async fn check_port_available(port: u16) -> PortCheckResult {
    let addr = std::net::SocketAddr::from(([0, 0, 0, 0], port));
    match tokio::net::TcpListener::bind(addr).await {
        Ok(_) => PortCheckResult {
            available: true,
            port,
            message: format!("Port {} is available", port),
        },
        Err(e) => {
            if is_tunnelwand_server(port).await {
                return PortCheckResult {
                    available: true,
                    port,
                    message: format!("TunnelWand server is already running on port {}", port),
                };
            }
            PortCheckResult {
                available: false,
                port,
                message: format!("Port {} is already in use: {}", port, e),
            }
        }
    }
}

/// Check whether the port is occupied by a TunnelWand server.
///
/// This is a loopback liveness probe used to tell "our own server is already
/// up" from "the port is taken by something else", not a security boundary —
/// so it deliberately skips certificate validation. The server presents a
/// self-signed certificate (see `shared/tls.rs`) that nothing local has a
/// trust anchor for, and the answer is only ever used to decide whether to
/// reuse the port. Anything reachable on 127.0.0.1 that can forge this
/// response could equally have bound the port itself.
pub async fn is_tunnelwand_server(port: u16) -> bool {
    let url = format!("https://127.0.0.1:{}/health", port);
    let client = match reqwest::Client::builder()
        .timeout(Duration::from_millis(700))
        .danger_accept_invalid_certs(true)
        .build()
    {
        Ok(client) => client,
        Err(_) => return false,
    };

    let response = match client.get(url).send().await {
        Ok(response) => response,
        Err(_) => return false,
    };

    match response.json::<serde_json::Value>().await {
        Ok(body) => body.get("app").and_then(|v| v.as_str()) == Some("TunnelWand"),
        Err(_) => false,
    }
}

/// Find a random available port in a range
pub async fn find_available_port(start_port: u16, end_port: u16) -> Option<u16> {
    use rand::Rng;
    let range_size = (end_port - start_port + 1) as usize;
    let offset = rand::thread_rng().gen_range(0..range_size);

    // Start from a random point and wrap around
    for i in 0..range_size {
        let port = start_port + ((offset + i) % range_size) as u16;
        let addr = std::net::SocketAddr::from(([0, 0, 0, 0], port));
        if tokio::net::TcpListener::bind(addr).await.is_ok() {
            return Some(port);
        }
    }
    None
}

#[cfg(test)]
mod address_tests {
    use super::*;

    fn pick(interfaces: &[(&str, &str)]) -> Option<String> {
        let list: Vec<_> = interfaces
            .iter()
            .map(|(name, ip)| (name.to_string(), ip.parse().unwrap()))
            .collect();
        home_network_address(&list).map(|ip| ip.to_string())
    }

    #[test]
    fn the_wifi_address_wins_over_tethering_vpns_and_containers() {
        let interfaces = [
            ("lo", "127.0.0.1"),
            ("docker0", "172.17.0.1"),
            ("CloudflareWARP", "100.96.0.2"),
            ("enp0s20f0u1", "10.52.166.183"),
            ("wlo1", "192.168.1.13"),
        ];
        assert_eq!(pick(&interfaces).as_deref(), Some("192.168.1.13"));
    }

    #[test]
    fn a_home_network_outside_192_168_is_still_found() {
        assert_eq!(pick(&[("tun0", "10.8.0.2"), ("eth0", "10.0.0.5")]).as_deref(), Some("10.0.0.5"));
        assert_eq!(pick(&[("tailscale0", "100.64.0.1")]), None);
    }
}
