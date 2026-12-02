package com.undefinedv2.rejuntebot.service.media;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import com.undefinedv2.rejuntebot.exception.media.UnsupportedMediaException;
import com.undefinedv2.rejuntebot.model.media.MediaAttachment;
import com.undefinedv2.rejuntebot.model.media.MediaKind;

class MediaInspectorTests {

	private final MediaInspector inspector = new MediaInspector();

	static byte[] bytes(int... values) {
		byte[] result = new byte[values.length];
		for (int i = 0; i < values.length; i++) {
			result[i] = (byte) values[i];
		}
		return result;
	}

	static byte[] ascii(String s) {
		return s.getBytes(StandardCharsets.ISO_8859_1);
	}

	public static final byte[] PNG = bytes(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0);

	@Test
	void detectaImagenes() {
		assertThat(inspector.inspect("a.jpg", bytes(0xFF, 0xD8, 0xFF, 0xE0, 0)).mimeType()).isEqualTo("image/jpeg");
		assertThat(inspector.inspect("a.png", PNG).mimeType()).isEqualTo("image/png");
		MediaAttachment gif = inspector.inspect("a.gif", ascii("GIF89a...."));
		assertThat(gif.kind()).isEqualTo(MediaKind.IMAGE);
		assertThat(gif.mimeType()).isEqualTo("image/gif");
	}

	@Test
	void detectaVideoMp4() {
		MediaAttachment video = inspector.inspect("a.mp4", ascii("\0\0\0\u0018ftypisom\0\0"));
		assertThat(video.kind()).isEqualTo(MediaKind.VIDEO);
		assertThat(video.mimeType()).isEqualTo("video/mp4");
	}

	@Test
	void detectaAudios() {
		assertThat(inspector.inspect("a.wav", ascii("RIFF\0\0\0\0WAVEfmt ")).mimeType()).isEqualTo("audio/wav");
		assertThat(inspector.inspect("a.mp3", ascii("ID3\u0004\0")).mimeType()).isEqualTo("audio/mpeg");
		assertThat(inspector.inspect("b.mp3", bytes(0xFF, 0xFB, 0x90, 0x00)).kind()).isEqualTo(MediaKind.AUDIO);
		assertThat(inspector.inspect("a.flac", ascii("fLaC\0\0")).mimeType()).isEqualTo("audio/flac");
	}

	@Test
	void ignoraElContentTypeQueDeclaraElCliente() {
		MockMultipartFile file = new MockMultipartFile("files", "foto.mp4", "video/mp4", PNG);
		assertThat(inspector.inspect(file).mimeType()).isEqualTo("image/png");
	}

	@Test
	void rechazaFormatosNoSoportados() {
		assertThatThrownBy(() -> inspector.inspect("a.txt", ascii("hola, tengo tomates")))
			.isInstanceOf(UnsupportedMediaException.class)
			.hasMessageContaining("a.txt");
		assertThatThrownBy(() -> inspector.inspect("a.webp", ascii("RIFF\0\0\0\0WEBPVP8 ")))
			.isInstanceOf(UnsupportedMediaException.class);
		assertThatThrownBy(() -> inspector.inspect("a.m4a", ascii("\0\0\0 ftypM4A \0\0")))
			.isInstanceOf(UnsupportedMediaException.class);
		assertThatThrownBy(() -> inspector.inspect("a.mov", ascii("\0\0\0\u0014ftypqt  \0\0")))
			.isInstanceOf(UnsupportedMediaException.class);
	}

	@Test
	void rechazaArchivoVacio() {
		MockMultipartFile empty = new MockMultipartFile("files", "vacio.png", "image/png", new byte[0]);
		assertThatThrownBy(() -> inspector.inspect(empty)).isInstanceOf(UnsupportedMediaException.class);
	}

}
