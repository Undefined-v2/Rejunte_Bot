package com.undefinedv2.rejuntebot.service.media;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import com.undefinedv2.rejuntebot.exception.media.UnsupportedMediaException;
import com.undefinedv2.rejuntebot.model.media.MediaAttachment;
import com.undefinedv2.rejuntebot.model.media.MediaKind;

/**
 * Detecta el tipo real de un archivo mirando sus primeros bytes y rechaza lo que el modelo no
 * soporta. Formatos aceptados (los que documenta Nemotron Omni): JPEG, PNG y GIF; MP4; WAV, MP3 y
 * FLAC.
 */
@Component
public class MediaInspector {

	public MediaAttachment inspect(MultipartFile file) {
		if (file.isEmpty()) {
			throw new UnsupportedMediaException("El archivo '" + file.getOriginalFilename() + "' está vacío.");
		}
		byte[] data;
		try {
			data = file.getBytes();
		}
		catch (IOException ex) {
			throw new UncheckedIOException("No se pudo leer el archivo subido", ex);
		}
		return inspect(file.getOriginalFilename(), data);
	}

	public MediaAttachment inspect(String filename, byte[] data) {
		String mimeType = detectMimeType(data);
		if (mimeType == null) {
			throw new UnsupportedMediaException("Formato no soportado en '" + filename
					+ "'. Mandá imágenes JPG, PNG o GIF, video MP4 o audio WAV, MP3 o FLAC.");
		}
		MediaKind kind = switch (mimeType.substring(0, mimeType.indexOf('/'))) {
			case "image" -> MediaKind.IMAGE;
			case "video" -> MediaKind.VIDEO;
			default -> MediaKind.AUDIO;
		};
		return new MediaAttachment(kind, mimeType, data);
	}

	static String detectMimeType(byte[] b) {
		if (startsWith(b, 0, 0xFF, 0xD8, 0xFF)) {
			return "image/jpeg";
		}
		if (startsWith(b, 0, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
			return "image/png";
		}
		if (startsWithAscii(b, 0, "GIF87a") || startsWithAscii(b, 0, "GIF89a")) {
			return "image/gif";
		}
		if (startsWithAscii(b, 4, "ftyp") && b.length >= 12) {
			String brand = new String(Arrays.copyOfRange(b, 8, 12), StandardCharsets.US_ASCII);
			// M4A/M4B son audio AAC y "qt  " es QuickTime (.mov): el modelo no los acepta.
			if (brand.startsWith("M4A") || brand.startsWith("M4B") || brand.equals("qt  ")) {
				return null;
			}
			return "video/mp4";
		}
		if (startsWithAscii(b, 0, "RIFF") && startsWithAscii(b, 8, "WAVE")) {
			return "audio/wav";
		}
		if (startsWithAscii(b, 0, "fLaC")) {
			return "audio/flac";
		}
		if (startsWithAscii(b, 0, "ID3") || (b.length >= 2 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xE0) == 0xE0)) {
			return "audio/mpeg";
		}
		return null;
	}

	private static boolean startsWith(byte[] b, int offset, int... expected) {
		if (b.length < offset + expected.length) {
			return false;
		}
		for (int i = 0; i < expected.length; i++) {
			if ((b[offset + i] & 0xFF) != expected[i]) {
				return false;
			}
		}
		return true;
	}

	private static boolean startsWithAscii(byte[] b, int offset, String expected) {
		return startsWith(b, offset, expected.chars().toArray());
	}

}
