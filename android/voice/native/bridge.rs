//! The mobile dispatcher uses the same one-claim-per-observation guard as OSKV.
//! Only integers cross JNI. No pointer is retained or dereferenced.
#[allow(dead_code)]
#[path = "../../../desktop/src/intent.rs"]
mod intent;

use intent::GestureTurn;
use std::sync::Mutex;

static ACTIVE: Mutex<Option<GestureTurn>> = Mutex::new(None);

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dsjohnny_oskv_NativeTurn_begin(
    _env: *mut (),
    _object: *mut (),
    turn: i64,
) {
    if let Ok(mut active) = ACTIVE.lock() {
        *active = (turn > 0).then(|| GestureTurn::new(turn as u64));
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dsjohnny_oskv_NativeTurn_claim(
    _env: *mut (),
    _object: *mut (),
    turn: i64,
    request: i64,
    observed: i64,
    current: i64,
) -> u8 {
    if turn <= 0 || request <= 0 || observed < 0 || current < 0 {
        return 0;
    }
    let Ok(mut active) = ACTIVE.lock() else {
        return 0;
    };
    u8::from(active.as_mut().is_some_and(|job| {
        job.claim(
            turn as u64,
            &request.to_string(),
            observed as u64,
            current as u64,
        )
    }))
}
