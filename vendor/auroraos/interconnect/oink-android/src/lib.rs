// SPDX-License-Identifier: GPL-3.0-only
//! Android host wiring for Oink's agent. The upstream agent owns device-group
//! state, pairing, session admission and communications.

pub mod clipboard;
pub mod displays;
pub mod pairing;

use anyhow::{Context, ensure};
use oink_agent::{
    api::AgentApi,
    host::{AgentHost, IpcMode},
    node::NodeOptions,
};
use oink_display::DisplayBackend;
use oink_network::MdnsMode;
use std::{net::SocketAddr, sync::Arc};

/// Owns the upstream agent and exposes its typed local API to platform adapters.
pub struct AndroidAgent {
    host: AgentHost,
}

impl AndroidAgent {
    /// The caller supplies Android implementations in `options` and an address
    /// assigned to the device's authenticated ZeroTier attachment.
    pub fn start(
        mut options: NodeOptions,
        bind: SocketAddr,
        displays: Arc<displays::AndroidDisplays>,
    ) -> anyhow::Result<Self> {
        ensure!(
            !bind.ip().is_unspecified()
                && !bind.ip().is_loopback()
                && !bind.ip().is_multicast()
                && bind.port() != 0,
            "Oink requires an assigned ZeroTier address and a fixed port"
        );
        ensure!(
            options.net.data_dir.is_absolute(),
            "Oink requires an absolute app-private data directory"
        );
        options.displays = displays.displays()?;
        options.display_backend = Some(displays);
        options.net.bind_ip = bind.ip();
        options.net.port = bind.port();
        options.net.os = "android".into();

        // Peers can be found by address through the Android directory. Do not
        // advertise the Android endpoint over unrelated physical interfaces.
        options.net.mdns = MdnsMode::Off;
        options.net.beacon = false;
        options.net.beacon_ports.clear();
        options.cursor_trail = false;

        let host = AgentHost::start_with(options, IpcMode::Off).context("start Oink Android agent")?;
        Ok(Self { host })
    }

    pub fn api(&self) -> Arc<dyn AgentApi> {
        self.host.api()
    }

    /// Wait for the upstream session owners and their sockets before rebinding.
    pub fn stop(self) {
        self.host.shutdown_and_wait();
    }
}
