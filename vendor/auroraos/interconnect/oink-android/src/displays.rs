// SPDX-License-Identifier: GPL-3.0-only
//! Android display snapshots consumed by Oink's existing layout owner.

use oink_display::{ChangeHandler, DisplayBackend, DisplayError, DisplayInfo};
use oink_foundation::geom::Rect;
use std::sync::Mutex;

/// Geometry obtained from Android DisplayManager for the chosen local display.
pub struct DisplaySnapshot {
    pub unique_id: String,
    pub name: String,
    pub width_px: u32,
    pub height_px: u32,
    pub rotation_deg: u16,
    pub builtin: bool,
}

#[derive(Default)]
struct DisplayState {
    selected: Option<DisplayInfo>,
    on_change: Option<ChangeHandler>,
}

#[derive(Default)]
pub struct AndroidDisplays {
    state: Mutex<DisplayState>,
}

impl AndroidDisplays {
    /// Publish the selected display or withdraw it on loss, lock or deselection.
    pub fn update(&self, snapshot: Option<DisplaySnapshot>) -> Result<(), DisplayError> {
        let next = snapshot.map(Self::translate).transpose()?;
        let changed = {
            let mut state = self.state.lock().map_err(|_| Self::unavailable())?;
            if state.selected == next {
                return Ok(());
            }
            state.selected = next;
            state.on_change.clone()
        };
        if let Some(handler) = changed {
            handler();
        }
        Ok(())
    }

    fn translate(value: DisplaySnapshot) -> Result<DisplayInfo, DisplayError> {
        if value.unique_id.is_empty()
            || value.unique_id.len() > 256
            || value.width_px == 0
            || value.height_px == 0
            || !matches!(value.rotation_deg, 0 | 90 | 180 | 270)
        {
            return Err(DisplayError::Platform("invalid Android display".into()));
        }
        Ok(DisplayInfo {
            key: format!("android:{}", value.unique_id),
            name: value.name,
            bounds: Rect::new(0.0, 0.0, f64::from(value.width_px), f64::from(value.height_px)),
            pixel_width: value.width_px,
            pixel_height: value.height_px,
            reference_extent: None,
            rotation_deg: value.rotation_deg,
            is_primary: true,
            is_builtin: value.builtin,
            is_virtual: false,
        })
    }

    fn unavailable() -> DisplayError {
        DisplayError::Platform("Android display state unavailable".into())
    }
}

impl DisplayBackend for AndroidDisplays {
    fn displays(&self) -> Result<Vec<DisplayInfo>, DisplayError> {
        let state = self.state.lock().map_err(|_| Self::unavailable())?;
        Ok(state.selected.iter().cloned().collect())
    }

    fn watch(&self, on_change: ChangeHandler) -> Result<(), DisplayError> {
        self.state.lock().map_err(|_| Self::unavailable())?.on_change = Some(on_change);
        Ok(())
    }
}
