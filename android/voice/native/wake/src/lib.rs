//! JNI for RoomKit's unmodified French wake detector. No audio leaves this process.
//! The Kotlin audio worker owns a session number, never a native pointer.
use jni::{
    JNIEnv,
    objects::{JObject, JShortArray, JString},
};
use roomkit::voice::{AudioFrame, WakeWordDetector};
use roomkit_providers_sherpa_onnx::{SherpaOnnxWakeWordConfig, SherpaOnnxWakeWordDetector};
use std::{
    panic::{AssertUnwindSafe, catch_unwind},
    path::Path,
    sync::Mutex,
};

const STREAM: &str = "oskv-mic";
const LIMIT: usize = 1600; // 100 ms of mono PCM16 at 16 kHz.
struct Session {
    id: i64,
    detector: Option<SherpaOnnxWakeWordDetector>,
}
static ACTIVE: Mutex<Session> = Mutex::new(Session {
    id: 0,
    detector: None,
});

fn open(model: &Path, cache: &Path, phrases: &str, profile: &str) -> Option<i64> {
    let max_distance = match profile {
        "cautious" => 0.0625,
        "balanced" => 0.125,
        "responsive" => 0.16,
        _ => return None,
    };
    let phrases: Vec<_> = phrases.split('\n').collect();
    if !(1..=2).contains(&phrases.len())
        || phrases.iter().any(|p| {
            !(2..=6).contains(&p.split_whitespace().count())
                || p.chars().count() > 48
                || p.chars().any(char::is_control)
        })
        || !model.is_absolute()
        || !cache.is_absolute()
        || !cache.is_dir()
    {
        return None;
    }
    // RoomKit generates a temporary vocabulary. Android apps cannot rely on /tmp.
    if let Err(existing) = tempfile::env::override_temp_dir(cache) {
        if existing != cache {
            return None;
        }
    }
    let config = SherpaOnnxWakeWordConfig {
        max_distance,
        ..Default::default()
    };
    let mut slot = ACTIVE.lock().ok()?;
    if let Some(old) = slot.detector.take() {
        old.close();
    }
    slot.id = slot.id.checked_add(1)?;
    slot.detector = Some(SherpaOnnxWakeWordDetector::kroko_fr(model, &phrases, &config).ok()?);
    Some(slot.id)
}

fn feed(id: i64, data: &[i16]) -> Option<bool> {
    if data.is_empty() || data.len() > LIMIT {
        return None;
    }
    let slot = ACTIVE.lock().ok()?;
    if slot.id != id {
        return None;
    }
    let samples: Vec<u8> = data.iter().flat_map(|x| x.to_le_bytes()).collect();
    let frame = AudioFrame::new(samples.into(), Default::default()).ok()?;
    Some(
        slot.detector
            .as_ref()?
            .process(&frame, STREAM)
            .ok()?
            .is_some(),
    )
}

fn clear(id: i64, close: bool) -> Option<()> {
    let mut slot = ACTIVE.lock().ok()?;
    if slot.id != id {
        return None;
    }
    if close {
        slot.detector.take()?.close();
    } else {
        slot.detector.as_ref()?.reset(STREAM);
    }
    Some(())
}

// A provider failure never represents a hit. Never unwind through the JVM.
fn guarded<T>(fallback: T, f: impl FnOnce() -> Option<T>) -> T {
    catch_unwind(AssertUnwindSafe(f))
        .ok()
        .flatten()
        .unwrap_or(fallback)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dsjohnny_oskv_NativeWake_open(
    mut env: JNIEnv,
    _receiver: JObject,
    directory: JString,
    scratch: JString,
    phrases: JString,
    sensitivity: JString,
) -> i64 {
    guarded(0, || {
        let path: String = env.get_string(&directory).ok()?.into();
        let cache: String = env.get_string(&scratch).ok()?.into();
        let words: String = env.get_string(&phrases).ok()?.into();
        let profile: String = env.get_string(&sensitivity).ok()?.into();
        open(Path::new(&path), Path::new(&cache), &words, &profile)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dsjohnny_oskv_NativeWake_feed(
    env: JNIEnv,
    _receiver: JObject,
    id: i64,
    samples: JShortArray,
    length: i32,
) -> i32 {
    guarded(-1, || {
        let count = usize::try_from(length).ok()?;
        if count == 0 || count > LIMIT || length > env.get_array_length(&samples).ok()? {
            return None;
        }
        let mut copy = [0i16; LIMIT];
        env.get_short_array_region(&samples, 0, &mut copy[..count])
            .ok()?;
        feed(id, &copy[..count]).map(i32::from)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dsjohnny_oskv_NativeWake_clear(
    _env: JNIEnv,
    _receiver: JObject,
    id: i64,
    close: u8,
) -> u8 {
    guarded(0, || clear(id, close != 0).map(|()| 1))
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn rejects_bad_configuration_without_loading_weights() {
        let dir = Path::new("/");
        for (phrase, sensitivity) in [
            ("bonjour", "balanced"),
            ("ok kit", "other"),
            ("ok a\nok b\nok c", "cautious"),
            ("ok kit\0", "responsive"),
        ] {
            assert_eq!(open(dir, dir, phrase, sensitivity), None);
        }
    }

    #[test]
    fn no_frame_without_a_live_session() {
        assert_eq!(feed(-1, &[0; LIMIT]), None);
        assert_eq!(feed(1, &[]), None);
        assert_eq!(feed(1, &[42; LIMIT + 1]), None);
        assert_eq!(clear(-1, true), None);
    }

    #[test]
    #[ignore = "requires the pinned Kroko model in OSKV_KROKO_DIR"]
    fn real_model_and_session_lifecycle() {
        let directory = std::env::var("OSKV_KROKO_DIR").unwrap();
        let cache = tempfile::tempdir().unwrap();
        let start = || {
            open(
                Path::new(&directory),
                cache.path(),
                "OK RoomKit\nOK Roume quitte",
                "balanced",
            )
            .unwrap()
        };
        let first = start();
        for _ in 0..50 {
            assert_eq!(feed(first, &[0; LIMIT]), Some(false));
        }
        assert_eq!(clear(first, false), Some(()));
        let next = start();
        assert_ne!(first, next);
        assert_eq!(clear(first, true), None);
        assert_eq!(feed(first, &[0; LIMIT]), None);
        assert_eq!(feed(next, &[0; LIMIT]), Some(false));
        assert_eq!(clear(next, true), Some(()));
        assert_eq!(feed(next, &[0; LIMIT]), None);
    }
}
