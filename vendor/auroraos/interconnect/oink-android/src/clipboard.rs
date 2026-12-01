// SPDX-License-Identifier: GPL-3.0-only
//! Adapts Android's consent-scoped text clipboard to Oink's clipboard owner.

use oink_clipboard::{
    ChangeHandler, ClipData, ClipSnapshot, ClipboardBackend, ClipboardError, NativeSpec, Sensitivity,
    content::{ReaderGuard, open_for},
    model::StandardFormat,
};
use oink_foundation::clipboard::ClipPlatform;
use std::{io::Read, sync::Mutex};

const MAX_TEXT_BYTES: usize = 1024 * 1024;

/// Android implements these operations on the clipboard owner thread. Calls
/// must fail when the user has disabled sharing, locked the device or changed user.
pub trait ClipboardAccess: Send + Sync {
    fn sequence(&self) -> u64;
    fn read_text(&self) -> Result<Option<(String, Sensitivity)>, ClipboardError>;
    fn publish_text(
        &self,
        text: &str,
        guard: &dyn Fn() -> std::io::Result<()>,
    ) -> Result<u64, ClipboardError>;
}

#[derive(Default)]
struct Observer {
    paused: bool,
    callback: Option<ChangeHandler>,
}

pub struct AndroidClipboard<T> {
    access: T,
    observer: Mutex<Observer>,
}

impl<T: ClipboardAccess> AndroidClipboard<T> {
    pub fn new(access: T) -> Self {
        Self {
            access,
            observer: Mutex::new(Observer::default()),
        }
    }

    /// Called by the Android clipboard listener after advancing its sequence.
    pub fn changed(&self) {
        let callback = self.observer.lock().ok().and_then(|observer| {
            if observer.paused { None } else { observer.callback.clone() }
        });
        if let Some(callback) = callback {
            callback();
        }
    }

    fn publish(
        &self,
        text: &str,
        sensitivity: Sensitivity,
        guard: &dyn Fn() -> std::io::Result<()>,
    ) -> Result<u64, ClipboardError> {
        if text.len() > MAX_TEXT_BYTES || sensitivity != Sensitivity::Normal {
            return Err(ClipboardError::Unsupported);
        }
        self.access.publish_text(text, guard)
    }
}

impl<T: ClipboardAccess> ClipboardBackend for AndroidClipboard<T> {
    fn change_count(&self) -> u64 {
        self.access.sequence()
    }

    fn read(&self) -> Result<ClipSnapshot, ClipboardError> {
        let sequence = self.access.sequence();
        let items = match self.access.read_text()? {
            Some((text, Sensitivity::Normal)) if text.len() <= MAX_TEXT_BYTES => {
                vec![ClipData::Text(text)]
            }
            _ => Vec::new(),
        };
        if sequence != self.access.sequence() {
            return Err(ClipboardError::Busy);
        }
        Ok(ClipSnapshot {
            items,
            sensitivity: Sensitivity::Normal,
            change_count: sequence,
        })
    }

    fn write(&self, items: &[ClipData], sensitivity: Sensitivity) -> Result<u64, ClipboardError> {
        let text = items.iter().find_map(|item| match item {
            ClipData::Text(text) => Some(text),
            _ => None,
        }).ok_or(ClipboardError::Unsupported)?;
        self.publish(text, sensitivity, &|| Ok(()))
    }

    fn write_native_guarded(&self, spec: NativeSpec, guard: ReaderGuard) -> Result<u64, ClipboardError> {
        if spec.sensitivity != Sensitivity::Normal {
            return Err(ClipboardError::Unsupported);
        }
        let representation = spec.inventory.items.iter()
            .filter(|item| item.file.is_none())
            .flat_map(|item| item.representations.iter())
            .find(|rep| rep.standard == Some(StandardFormat::Text))
            .ok_or(ClipboardError::Unsupported)?;
        let mut bytes = Vec::new();
        open_for(spec.contents.as_ref(), representation.id, ClipPlatform::Unknown)
            .map_err(|_| ClipboardError::Unsupported)?
            .take((MAX_TEXT_BYTES + 1) as u64)
            .read_to_end(&mut bytes)
            .map_err(|_| ClipboardError::Platform("could not read clipboard text".into()))?;
        if bytes.len() > MAX_TEXT_BYTES {
            return Err(ClipboardError::Unsupported);
        }
        let text = std::str::from_utf8(&bytes).map_err(|_| ClipboardError::Unsupported)?;
        self.publish(text, spec.sensitivity, guard.as_ref())
    }

    fn watch(&self, on_change: ChangeHandler) -> Result<(), ClipboardError> {
        self.observer.lock().map_err(|_| ClipboardError::Busy)?.callback = Some(on_change);
        Ok(())
    }

    fn set_watch_paused(&self, paused: bool) -> Result<(), ClipboardError> {
        self.observer.lock().map_err(|_| ClipboardError::Busy)?.paused = paused;
        Ok(())
    }
}
