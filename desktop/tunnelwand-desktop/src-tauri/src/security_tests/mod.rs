//! Regression tests for the security audit findings. Each test names the
//! finding(s) it guards (`F12`), and drives the real router or service so
//! that reintroducing the flaw fails the build.

mod abuse;
mod errors;
mod guards;
mod harness;
mod identity;
mod library_access;
mod watch_together;
