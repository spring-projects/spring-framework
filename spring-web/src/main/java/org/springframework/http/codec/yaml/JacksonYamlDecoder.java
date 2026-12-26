/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.http.codec.yaml;

import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.reactivestreams.Publisher;
import reactor.core.publisher.Flux;
import tools.jackson.databind.cfg.MapperBuilder;
import tools.jackson.dataformat.yaml.YAMLMapper;

import org.springframework.core.ResolvableType;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.MediaType;
import org.springframework.http.codec.AbstractJacksonDecoder;
import org.springframework.util.MimeType;

/**
 * Decode bytes into YAML and convert to Objects with Jackson 3.x.
 *
 * <p>Stream decoding is currently not supported.
 *
 * @author Sebastien Deleuze
 * @since 7.1
 * @see JacksonYamlEncoder
 */
public class JacksonYamlDecoder extends AbstractJacksonDecoder<YAMLMapper> {

	private static final MimeType[] DEFAULT_YAML_MIME_TYPES = new MimeType[] {
			MediaType.APPLICATION_YAML,
			new MediaType("application", "*+yaml")
	};


	/**
	 * Construct a new instance with a {@link YAMLMapper} customized with the
	 * {@link tools.jackson.databind.JacksonModule}s found by
	 * {@link MapperBuilder#findModules(ClassLoader)}.
	 */
	public JacksonYamlDecoder() {
		super(YAMLMapper.builder(), DEFAULT_YAML_MIME_TYPES);
	}

	/**
	 * Construct a new instance with the provided {@link YAMLMapper.Builder}
	 * customized with the {@link tools.jackson.databind.JacksonModule}s
	 * found by {@link MapperBuilder#findModules(ClassLoader)}.
	 * @see YAMLMapper#builder()
	 */
	public JacksonYamlDecoder(YAMLMapper.Builder builder) {
		super(builder, DEFAULT_YAML_MIME_TYPES);
	}

	/**
	 * Construct a new instance with the provided {@link YAMLMapper}.
	 * @see YAMLMapper#builder()
	 */
	public JacksonYamlDecoder(YAMLMapper mapper) {
		super(mapper, DEFAULT_YAML_MIME_TYPES);
	}

	/**
	 * Construct a new instance with the provided {@link YAMLMapper.Builder}
	 * customized with the {@link tools.jackson.databind.JacksonModule}s
	 * found by {@link MapperBuilder#findModules(ClassLoader)}, and
	 * {@link MimeType}s.
	 * @see YAMLMapper#builder()
	 */
	public JacksonYamlDecoder(YAMLMapper.Builder builder, MimeType... mimeTypes) {
		super(builder, mimeTypes);
	}

	/**
	 * Construct a new instance with the provided {@link YAMLMapper} and {@link MimeType}s.
	 * @see YAMLMapper#builder()
	 */
	public JacksonYamlDecoder(YAMLMapper mapper, MimeType... mimeTypes) {
		super(mapper, mimeTypes);
	}


	@Override
	public boolean canDecode(ResolvableType elementType, @Nullable MimeType mimeType) {
		return (super.canDecode(elementType, mimeType) && String.class != elementType.toClass());
	}

	@Override
	public Flux<Object> decode(Publisher<DataBuffer> input, ResolvableType elementType, @Nullable MimeType mimeType,
			@Nullable Map<String, Object> hints) {

		throw new UnsupportedOperationException("Stream decoding is currently not supported");
	}

}
