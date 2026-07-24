//! JNI Bridge module - callbacks from Rust to Kotlin

use std::sync::OnceLock;
use jni::{JNIEnv, JavaVM};
use jni::objects::{GlobalRef, JObject};
use log::{error, warn};

/// Callback object wrapper - holds a global reference to the Kotlin callback
pub struct JniCallback {
    vm: JavaVM,
    callback_ref: GlobalRef,
}

impl JniCallback {
    /// Create a new callback wrapper from a local JObject reference
    pub fn new(env: &mut JNIEnv, obj: &JObject) -> Self {
        let vm = env.get_java_vm().expect("Failed to get JavaVM");
        let global_ref = env.new_global_ref(obj).expect("Failed to create global ref");

        Self {
            vm,
            callback_ref: global_ref,
        }
    }

    /// Call Kotlin's onPageCrawled(jsonResult: String)
    pub fn on_page_crawled(&self, json: &str) {
        self.call_kotlin_method("onPageCrawled", "(Ljava/lang/String;)V", json);
    }

    /// Call Kotlin's onCrawlComplete(jsonStats: String)
    pub fn on_crawl_complete(&self, json: &str) {
        self.call_kotlin_method("onCrawlComplete", "(Ljava/lang/String;)V", json);
    }

    /// Call Kotlin's onLog(level: Int, message: String)
    pub fn on_log(&self, level: i32, message: &str) {
        self.call_kotlin_method_int_string("onLog", "(ILjava/lang/String;)V", level, message);
    }

    /// Call Kotlin's onError(message: String)
    pub fn on_error(&self, message: &str) {
        self.call_kotlin_method("onError", "(Ljava/lang/String;)V", message);
    }

    /// Call Kotlin's onFileExtracted(jsonFile: String)
    pub fn on_file_extracted(&self, json: &str) {
        self.call_kotlin_method("onFileExtracted", "(Ljava/lang/String;)V", json);
    }

    /// Generic method caller: void method(String)
    fn call_kotlin_method(&self, method: &str, sig: &str, arg: &str) {
        let mut env = match self.vm.attach_current_thread() {
            Ok(e) => e,
            Err(e) => {
                error!("Failed to attach thread for callback: {}", e);
                return;
            }
        };

        let j_str = match env.new_string(arg) {
            Ok(s) => s,
            Err(e) => {
                error!("Failed to create JNI string: {}", e);
                return;
            }
        };

        let class = match env.object_class(&self.callback_ref) {
            Ok(c) => c,
            Err(e) => {
                error!("Failed to get callback class: {}", e);
                return;
            }
        };

        let method_id = match env.get_method_id(&class, method, sig) {
            Ok(id) => id,
            Err(e) => {
                warn!("Method {} not found: {}", method, e);
                return;
            }
        };

        if let Err(e) = env.call_method(
            &self.callback_ref,
            method_id,
            &[jni::objects::JValue::Object(&j_str.into())],
        ) {
            error!("Failed to call {}: {}", method, e);
        }
    }

    /// Generic method caller: void method(int, String)
    fn call_kotlin_method_int_string(&self, method: &str, sig: &str, int_arg: i32, str_arg: &str) {
        let mut env = match self.vm.attach_current_thread() {
            Ok(e) => e,
            Err(e) => {
                error!("Failed to attach thread for callback: {}", e);
                return;
            }
        };

        let j_str = match env.new_string(str_arg) {
            Ok(s) => s,
            Err(e) => {
                error!("Failed to create JNI string: {}", e);
                return;
            }
        };

        let class = match env.object_class(&self.callback_ref) {
            Ok(c) => c,
            Err(e) => {
                error!("Failed to get callback class: {}", e);
                return;
            }
        };

        let method_id = match env.get_method_id(&class, method, sig) {
            Ok(id) => id,
            Err(e) => {
                warn!("Method {} not found: {}", method, e);
                return;
            }
        };

        if let Err(e) = env.call_method(
            &self.callback_ref,
            method_id,
            &[
                jni::objects::JValue::Int(int_arg),
                jni::objects::JValue::Object(&j_str.into()),
            ],
        ) {
            error!("Failed to call {}: {}", method, e);
        }
    }
}

// Drop implementation - the GlobalRef is automatically cleaned up
impl Drop for JniCallback {
    fn drop(&mut self) {
        // GlobalRef will be released when dropped
        log::debug!("JniCallback dropped");
    }
}
