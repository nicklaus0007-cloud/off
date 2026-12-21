use jni::{objects::{JByteArray, JClass}, sys::jintArray, JNIEnv};
use std::ptr::null_mut;

#[no_mangle]
pub extern "system" fn Java_app_odf_local_Scan_detectCorners(
    env: JNIEnv, _: JClass, image: JByteArray, width: i32, height: i32
) -> jintArray {
    let Ok(bytes) = env.convert_byte_array(&image) else { return null_mut() };
    let Some(points) = crate::detect::detect(&bytes, width as usize, height as usize) else {
        return null_mut();
    };
    let Ok(array) = env.new_int_array(8) else { return null_mut() };
    if env.set_int_array_region(&array, 0, &points).is_err() { return null_mut() }
    array.into_raw()
}
