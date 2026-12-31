package ru.slaviki.horror.gear.client;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/** Кадры кассеты. Encoder кэширует BufferedImage/ImageWriter для нулевых аллокаций на потоке кодировщика. */
final class Jpeg {
	private Jpeg() {
	}

	static final class Encoder implements AutoCloseable {
		private BufferedImage image;
		private byte[] into;
		private ImageWriter writer;
		private ImageWriteParam param;
		private final ByteArrayOutputStream bytes = new ByteArrayOutputStream(16_384);
		private int width;
		private int height;

		byte[] encode(byte[] bgr, int width, int height, int limit) throws IOException {
			if (image == null || this.width != width || this.height != height) {
				this.width = width;
				this.height = height;
				image = new BufferedImage(width, height, BufferedImage.TYPE_3BYTE_BGR);
				into = ((DataBufferByte) image.getRaster().getDataBuffer()).getData();
			}
			if (writer == null) {
				writer = ImageIO.getImageWritersByFormatName("jpeg").next();
				param = writer.getDefaultWriteParam();
				param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			}
			int row = width * 3;
			for (int y = 0; y < height; y++) {
				System.arraycopy(bgr, (height - 1 - y) * row, into, y * row, row);
			}
			for (float quality = .6f; quality > .05f; quality -= .15f) {
				bytes.reset();
				try (var out = new MemoryCacheImageOutputStream(bytes)) {
					param.setCompressionQuality(quality);
					writer.setOutput(out);
					writer.write(null, new IIOImage(image, null, null), param);
				}
				if (bytes.size() <= limit) {
					return bytes.toByteArray();
				}
			}
			throw new IOException("кадр не сжался до " + limit);
		}

		@Override
		public void close() {
			if (writer != null) {
				writer.dispose();
				writer = null;
				param = null;
			}
			image = null;
			into = null;
		}
	}

	/** Одноразовое кодирование (совместимость) */
	static byte[] encode(byte[] bgr, int width, int height, int limit) throws IOException {
		try (Encoder enc = new Encoder()) {
			return enc.encode(bgr, width, height, limit);
		}
	}

	/** Пиксели ARGB. Кадр мог прислать кто угодно, поэтому размер проверяем до распаковки. */
	static int[] decode(byte[] jpeg, int width, int height) throws IOException {
		ImageReader reader = ImageIO.getImageReadersByFormatName("jpeg").next();
		try (var in = new MemoryCacheImageInputStream(new ByteArrayInputStream(jpeg))) {
			reader.setInput(in, true, true);
			if (reader.getWidth(0) != width || reader.getHeight(0) != height) {
				throw new IOException("кадр " + reader.getWidth(0) + "x" + reader.getHeight(0));
			}
			return reader.read(0).getRGB(0, 0, width, height, null, 0, width);
		} finally {
			reader.dispose();
		}
	}
}
