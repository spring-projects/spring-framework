/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.http.codec.protobuf;

import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import com.google.protobuf.Message;
import com.google.protobuf.util.JsonFormat;
import org.jspecify.annotations.Nullable;
import org.reactivestreams.Publisher;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import org.springframework.core.ResolvableType;
import org.springframework.core.codec.AbstractDecoder;
import org.springframework.core.codec.DecodingException;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.MediaType;
import org.springframework.util.ConcurrentReferenceHashMap;
import org.springframework.util.MimeType;

/**
 * A {@code Decoder} that reads a JSON byte stream and converts it to
 * <a href="https://developers.google.com/protocol-buffers/">Google Protocol Buffers</a>
 * {@link com.google.protobuf.Message}s.
 *
 * <p>Flux deserialized via
 * {@link #decode(Publisher, ResolvableType, MimeType, Map)} are not supported
 * because the Protobuf Java Util library does not provide a non-blocking parser
 * that splits a JSON stream into tokens.
 * Applications should consider decoding to {@code Mono<Message>} or
 * {@code Mono<List<Message>>}, which will use the supported
 * {@link #decodeToMono(Publisher, ResolvableType, MimeType, Map)}.
 *
 * <p>To generate {@code Message} Java classes, you need to install the
 * {@code protoc} binary.
 *
 * <p>This decoder requires Protobuf 3.29 or higher, and supports
 * {@code "application/json"} and {@code "application/*+json"} with
 * the official {@code "com.google.protobuf:protobuf-java-util"} library.
 *
 * @author Brian Clozel
 * @since 6.2
 * @see ProtobufJsonEncoder
 */
public class ProtobufJsonDecoder extends AbstractDecoder<Message> {

	private static final MimeType[] DEFAULT_JSON_MIME_TYPES = new MimeType[] {
			MediaType.APPLICATION_JSON,
			new MediaType("application", "*+json")};

	private static final Map<Class<?>, Method> methodCache = new ConcurrentReferenceHashMap<>();

	private final JsonFormat.Parser parser;

	private int maxMessageSize = 256 * 1024;


	/**
	 * Construct a new {@link ProtobufJsonDecoder} using a default {@link JsonFormat.Parser}.
	 */
	public ProtobufJsonDecoder() {
		this(JsonFormat.parser(), DEFAULT_JSON_MIME_TYPES);
	}

	/**
	 * Construct a new {@link ProtobufJsonDecoder} using the given {@link JsonFormat.Parser}.
	 * @param parser the {@link JsonFormat.Parser} to use
	 */
	public ProtobufJsonDecoder(JsonFormat.Parser parser) {
		this(parser, DEFAULT_JSON_MIME_TYPES);
	}

	/**
	 * Construct a new {@link ProtobufJsonDecoder} using a default {@link JsonFormat.Parser}
	 * and custom MIME types.
	 * @param supportedMimeTypes the custom MIME types to use
	 * @since 7.1.1
	 */
	public ProtobufJsonDecoder(MimeType... supportedMimeTypes) {
		this(JsonFormat.parser(), supportedMimeTypes);
	}

	/**
	 * Construct a new {@link ProtobufJsonDecoder} using the given {@link JsonFormat.Parser}
	 * and custom MIME types.
	 * @param parser the {@link JsonFormat.Parser} to use
	 * @param supportedMimeTypes the custom MIME types to use
	 * @since 7.1.1
	 */
	public ProtobufJsonDecoder(JsonFormat.Parser parser, MimeType... supportedMimeTypes) {
		super(supportedMimeTypes);
		this.parser = parser;
	}


	/**
	 * The max size allowed per message.
	 * <p>By default, this is set to 256K.
	 * @param maxMessageSize the max size per message, or -1 for unlimited
	 */
	public void setMaxMessageSize(int maxMessageSize) {
		this.maxMessageSize = maxMessageSize;
	}

	/**
	 * Return the {@link #setMaxMessageSize configured} message size limit.
	 */
	public int getMaxMessageSize() {
		return this.maxMessageSize;
	}


	@Override
	public boolean canDecode(ResolvableType elementType, @Nullable MimeType mimeType) {
		return Message.class.isAssignableFrom(elementType.toClass()) && super.canDecode(elementType, mimeType);
	}

	@Override
	public Flux<Message> decode(
			Publisher<DataBuffer> inputStream, ResolvableType targetType, @Nullable MimeType mimeType,
			@Nullable Map<String, Object> hints) {

		return Flux.error(new UnsupportedOperationException(
				"Protobuf decoder does not support Flux, use Mono<List<...>> instead."));
	}

	@Override
	public Message decode(
			DataBuffer dataBuffer, ResolvableType targetType, @Nullable MimeType mimeType,
			@Nullable Map<String, Object> hints) throws DecodingException {

		try {
			Message.Builder builder = getMessageBuilder(targetType.toClass());
			this.parser.merge(new InputStreamReader(dataBuffer.asInputStream(), StandardCharsets.UTF_8), builder);
			return builder.build();
		}
		catch (Exception ex) {
			throw new DecodingException("Could not read Protobuf message: " + ex.getMessage(), ex);
		}
		finally {
			DataBufferUtils.release(dataBuffer);
		}
	}

	@Override
	public Mono<Message> decodeToMono(
			Publisher<DataBuffer> inputStream, ResolvableType elementType, @Nullable MimeType mimeType,
			@Nullable Map<String, Object> hints) {

		return DataBufferUtils.join(inputStream, this.maxMessageSize)
				.map(dataBuffer -> decode(dataBuffer, elementType, mimeType, hints))
				.onErrorMap(DataBufferLimitException.class,
						exc -> new DecodingException("Could not decode JSON as Protobuf message", exc));
	}


	/**
	 * Create a new {@code Message.Builder} instance for the given class.
	 * <p>This method uses a ConcurrentHashMap for caching method lookups.
	 */
	protected static Message.Builder getMessageBuilder(Class<?> clazz) throws Exception {
		Method method = methodCache.get(clazz);
		if (method == null) {
			method = clazz.getMethod("newBuilder");
			methodCache.put(clazz, method);
		}
		return (Message.Builder) method.invoke(clazz);
	}

}
