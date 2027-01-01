package org.bsc.langgraph4j.spring.ai.serializer.std;

import org.bsc.langgraph4j.serializer.std.NullableObjectSerializer;
import org.bsc.langgraph4j.serializer.std.StdSerializer;
import org.springframework.ai.content.Media;
import org.springframework.util.MimeType;

import java.io.IOException;
import java.io.ObjectInput;
import java.io.ObjectOutput;
import java.net.MalformedURLException;
import java.net.URISyntaxException;
import java.net.URL;

public class MediaSerializer implements NullableObjectSerializer<Media> {

    // Markers written in place of the length of the byte array when the data isn't a byte array.
    // They are negative, so the media written by the previous versions can still be read
    private static final int TEXT_DATA = -1;
    private static final int URL_DATA = -2;

    @Override
    public void write(Media object, ObjectOutput out) throws IOException {

        writeNullableUTF( object.getId(), out );
        writeNullableUTF( object.getName(), out );
        out.writeUTF("%s/%s".formatted( object.getMimeType().getType(),
                                        object.getMimeType().getSubtype()));
        // the data is a byte array, a string (URI or base64) or a URL
        final var data = object.getData();
        if( data instanceof byte[] bytes ) {
            out.writeInt( bytes.length );
            out.write( bytes );
        }
        else {
            out.writeInt( data instanceof URL ? URL_DATA : TEXT_DATA );
            StdSerializer.writeUTF( data.toString(), out );
        }
    }

    @Override
    public Media read(ObjectInput in) throws IOException, ClassNotFoundException {

        var resultBuilder = Media.builder();

        readNullableUTF(in).ifPresent(resultBuilder::id);
        readNullableUTF(in).ifPresent(resultBuilder::name);

        var mimeType = in.readUTF();
        resultBuilder.mimeType(MimeType.valueOf(mimeType));

        var dataLength = in.readInt();
        switch( dataLength ) {
            case TEXT_DATA -> resultBuilder.data( StdSerializer.readUTF(in) );
            case URL_DATA -> {
                final var data = StdSerializer.readUTF(in);
                try {
                    final var uri = new java.net.URI( data );
                    resultBuilder.data( uri.toURL() );
                } catch (URISyntaxException | MalformedURLException  e) {
                    throw new IOException("Url format '%s' is invalid".formatted(data), e);
                }
            }
            default -> {
                final var data = new byte[dataLength];
                in.readFully(data);
                resultBuilder.data(data);
            }
        }

        return resultBuilder.build();
    }
}
