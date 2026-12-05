package com.openggf.graphics;

import java.nio.ByteBuffer;

import static com.openggf.platform.gl.GL.GL_NEAREST;
import static com.openggf.platform.gl.GL.GL_RGBA;
import static com.openggf.platform.gl.GL.GL_TEXTURE_2D;
import static com.openggf.platform.gl.GL.GL_TEXTURE_MAG_FILTER;
import static com.openggf.platform.gl.GL.GL_TEXTURE_MIN_FILTER;
import static com.openggf.platform.gl.GL.GL_TEXTURE_WRAP_S;
import static com.openggf.platform.gl.GL.GL_TEXTURE_WRAP_T;
import static com.openggf.platform.gl.GL.GL_UNSIGNED_BYTE;
import static com.openggf.platform.gl.GL.glBindTexture;
import static com.openggf.platform.gl.GL.glGenTextures;
import static com.openggf.platform.gl.GL.glTexImage2D;
import static com.openggf.platform.gl.GL.glTexParameteri;
import static com.openggf.platform.gl.GL.GL_CLAMP_TO_EDGE;

/** Engine-internal seam for palette texture uploads. */
interface UnderwaterPaletteUploadOps {
	int createTexture();

	void configureTexture(int textureId);

	void uploadTexture(int textureId, int totalLines, ByteBuffer rgbaBytes);
}

final class OpenGlUnderwaterPaletteUploadOps implements UnderwaterPaletteUploadOps {
	@Override
	public int createTexture() {
		return glGenTextures();
	}

	@Override
	public void configureTexture(int textureId) {
		glBindTexture(GL_TEXTURE_2D, textureId);
		glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
		glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
		glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
		glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
	}

	@Override
	public void uploadTexture(int textureId, int totalLines, ByteBuffer rgbaBytes) {
		glBindTexture(GL_TEXTURE_2D, textureId);
		glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, 16, totalLines, 0,
				GL_RGBA, GL_UNSIGNED_BYTE, rgbaBytes);
	}
}
