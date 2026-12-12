/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.http.codec.yaml;

import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.reactivestreams.Publisher;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import tools.jackson.databind.cfg.MapperBuilder;
import tools.jackson.dataformat.yaml.YAMLMapper;

import org.springframework.core.ResolvableType;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferFactory;
import org.springframework.http.MediaType;
import org.springframework.http.codec.AbstractJacksonEncoder;
import org.springframework.util.MimeType;

/**
 * Encode from an {@code Object} to bytes of YAML objects using Jackson 3.x.
 *
 * <p>Stream encoding is currently not supported, but a single value
 * can be encoded, for example as a {@code Mono}.
 *
 * @author Sebastien Deleuze
 * @since 7.1
 * @see JacksonYamlDecoder
 */
public class JacksonYamlEncoder extends AbstractJacksonEncoder<YAMLMapper> {

	private static final MimeType[] DEFAULT_YAML_MIME_TYPES = new MimeType[] {
			MediaType.APPLICATION_YAML,
			new MediaType("application", "*+yaml")
	};


	/**
	 * Construct a new instance with a {@link YAMLMapper} customized with the
	 * {@link tools.jackson.databind.JacksonModule}s found by
	 * {@link MapperBuilder#findModules(ClassLoader)}.
	 */
	public JacksonYamlEncoder() {
		super(YAMLMapper.builder(), DEFAULT_YAML_MIME_TYPES);
	}

	/**
	 * Construct a new instance with the provided {@link YAMLMapper.Builder}
	 * customized with the {@link tools.jackson.databind.JacksonModule}s
	 * found by {@link MapperBuilder#findModules(ClassLoader)}.
	 * @see YAMLMapper#builder()
	 */
	public JacksonYamlEncoder(YAMLMapper.Builder builder) {
		super(builder, DEFAULT_YAML_MIME_TYPES);
	}

	/**
	 * Construct a new instance with the provided {@link YAMLMapper}.
	 * @see YAMLMapper#builder()
	 */
	public JacksonYamlEncoder(YAMLMapper mapper) {
		super(mapper, DEFAULT_YAML_MIME_TYPES);
	}

	/**
	 * Construct a new instance with the provided {@link YAMLMapper.Builder}
	 * customized with the {@link tools.jackson.databind.JacksonModule}s
	 * found by {@link MapperBuilder#findModules(ClassLoader)}, and
	 * {@link MimeType}s.
	 * @see YAMLMapper#builder()
	 */
	public JacksonYamlEncoder(YAMLMapper.Builder builder, MimeType... mimeTypes) {
		super(builder, mimeTypes);
	}

	/**
	 * Construct a new instance with the provided {@link YAMLMapper} and {@link MimeType}s.
	 * @see YAMLMapper#builder()
	 */
	public JacksonYamlEncoder(YAMLMapper mapper, MimeType... mimeTypes) {
		super(mapper, mimeTypes);
	}


	@Override
	public boolean canEncode(ResolvableType elementType, @Nullable MimeType mimeType) {
		return (super.canEncode(elementType, mimeType) && String.class != elementType.toClass());
	}

	@Override
	public Flux<DataBuffer> encode(Publisher<?> inputStream, DataBufferFactory bufferFactory, ResolvableType elementType,
			@Nullable MimeType mimeType, @Nullable Map<String, Object> hints) {

		if (inputStream instanceof Mono) {
			return super.encode(inputStream, bufferFactory, elementType, mimeType, hints);
		}
		throw new UnsupportedOperationException("Stream encoding is currently not supported");
	}

}
