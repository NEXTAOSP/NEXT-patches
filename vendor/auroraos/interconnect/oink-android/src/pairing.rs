// SPDX-License-Identifier: GPL-3.0-only
//! Narrow local command adapter for the Android pairing screen.

use crate::AndroidAgent;
use anyhow::{Context, ensure};
use oink_agent::{
    api::{ApiResult, DeviceKey, pairing::PairTarget},
    device_cards::DecimalU64,
};
use serde::{Deserialize, Serialize};
use std::net::IpAddr;

const MAX_COMMAND_BYTES: usize = 8192;

#[derive(Deserialize)]
#[serde(tag = "command", rename_all = "snake_case", deny_unknown_fields)]
enum Command {
    Group,
    Pairings,
    Query {
        operation_id: String,
        generation: DecimalU64,
        ip: IpAddr,
        port: Option<u16>,
    },
    ReleaseQuery {
        query_id: String,
        generation: DecimalU64,
    },
    Start {
        operation_id: String,
        target: PairTarget,
    },
    Accept {
        pair_id: String,
        revision: DecimalU64,
    },
    Decline {
        pair_id: String,
        revision: DecimalU64,
    },
    Cancel {
        pair_id: String,
        revision: DecimalU64,
    },
    Code {
        pair_id: String,
    },
    SubmitCode {
        pair_id: String,
        revision: DecimalU64,
        attempt: u8,
        code: String,
    },
    RemoveMember {
        device: DeviceKey,
    },
    LeaveGroup,
}

impl AndroidAgent {
    /// Invoke from the UI's worker, never from an input or network callback.
    /// Manual address discovery is constrained by the Android ZeroTier service.
    pub fn pairing_command(
        &self,
        request: &[u8],
        has_zerotier_route: impl FnOnce(IpAddr) -> bool,
    ) -> anyhow::Result<String> {
        ensure!(request.len() <= MAX_COMMAND_BYTES, "pairing command too large");
        let command = serde_json::from_slice(request).context("invalid pairing command")?;
        let api = self.api();
        match command {
            Command::Group => encode(api.group()),
            Command::Pairings => encode(api.pairings()),
            Command::Query { operation_id, generation, ip, port } => {
                ensure!(port != Some(0) && has_zerotier_route(ip), "address outside ZeroTier");
                encode(api.query_pairing_address(operation_id, generation, ip.to_string(), port))
            }
            Command::ReleaseQuery { query_id, generation } => {
                encode(api.release_pairing_query(query_id, generation))
            }
            Command::Start { operation_id, target } => encode(api.start_pairing(operation_id, target)),
            Command::Accept { pair_id, revision } => encode(api.accept_pairing(pair_id, revision)),
            Command::Decline { pair_id, revision } => encode(api.decline_pairing(pair_id, revision)),
            Command::Cancel { pair_id, revision } => encode(api.cancel_pairing(pair_id, revision)),
            Command::Code { pair_id } => encode(api.pairing_code(pair_id)),
            Command::SubmitCode { pair_id, revision, attempt, code } => {
                encode(api.submit_pairing_code(pair_id, revision, attempt, code))
            }
            Command::RemoveMember { device } => encode(api.remove_member(device)),
            Command::LeaveGroup => encode(api.leave_group()),
        }
    }
}

fn encode<T: Serialize>(result: ApiResult<T>) -> anyhow::Result<String> {
    let value = result.map_err(|error| anyhow::anyhow!("{error}"))?;
    serde_json::to_string(&value).context("serialize Oink pairing reply")
}
