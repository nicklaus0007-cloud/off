use jni::{objects::{JByteArray, JClass}, sys::jfloatArray, JNIEnv};
use std::ptr::null_mut;

#[no_mangle]
pub extern "system" fn Java_app_off_local_Scan_cleanPage(
    env: JNIEnv, _: JClass, image: jni::objects::JIntArray, width: i32, height: i32, mode: i32
) -> jni::sys::jboolean {
    if !(1..=2600).contains(&width) || !(1..=2600).contains(&height)
        || env.get_array_length(&image).ok() != Some(width * height) {
        return 0;
    }
    let mut pixels = vec![0; (width * height) as usize];
    if env.get_int_array_region(&image, 0, &mut pixels).is_err()
        || !crate::cleanup::clean(&mut pixels, width as usize, height as usize, mode) {
        return 0;
    }
    env.set_int_array_region(&image, 0, &pixels).is_ok() as u8
}

#[no_mangle]
pub extern "system" fn Java_app_off_local_Scan_detectCorners(
    env: JNIEnv, _: JClass, image: JByteArray, width: i32, height: i32
) -> jfloatArray {
    let Ok(bytes) = env.convert_byte_array(&image) else { return null_mut() };
    let Some(points) = crate::detect::detect(&bytes, width as usize, height as usize) else {
        return null_mut();
    };
    let Ok(array) = env.new_float_array(8) else { return null_mut() };
    if env.set_float_array_region(&array, 0, &points).is_err() { return null_mut() }
    array.into_raw()
}
