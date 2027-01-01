/// Generate a QR code as a base64-encoded PNG data URI
pub fn generate_qr_base64(data: &str) -> Result<String, String> {
    let qr = qrcode::QrCode::new(data.as_bytes()).map_err(|e| e.to_string())?;
    let img = qr.render::<image::Luma<u8>>().quiet_zone(true).build();
    let mut buf = Vec::new();
    {
        let mut cursor = std::io::Cursor::new(&mut buf);
        image::DynamicImage::ImageLuma8(img)
            .write_to(&mut cursor, image::ImageFormat::Png)
            .map_err(|e| e.to_string())?;
    }

    let b64 = base64::Engine::encode(&base64::engine::general_purpose::STANDARD, &buf);
    Ok(format!("data:image/png;base64,{}", b64))
}
