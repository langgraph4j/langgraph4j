package org.bsc.langgraph4j.spring.ai.serializer.jackson;

import org.bsc.langgraph4j.prebuilt.MessagesState;
import org.bsc.langgraph4j.state.AgentState;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.content.Media;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.MimeType;

import java.net.URI;
import java.net.URL;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

public class UserMessageSerializeTest {
    private static class State extends MessagesState<Message> {
        public State(Map<String, Object> initData) {
            super(initData);
        }
    }

    public Media loadImageContentResource(String imagePath, String mimeType) {

        var resource = new ClassPathResource(imagePath);

        return Media.builder()
                    .mimeType( MimeType.valueOf(mimeType) )
                    .data( resource )
                    .build();

    }

    @Test
    public void ImageContentSerializerTest() throws Exception {

        final var media = loadImageContentResource("/ReAct_image.png", "image/png");

        var serializer = new SpringAIJacksonStateSerializer<>(AgentState::new);

        var stateData = Map.<String,Object>of("image", media );

        var jsonString = serializer.writeDataAsString( stateData );

        assertNotNull( jsonString );

        var newStateData = serializer.readDataFromString( jsonString ).data();

        assertNotNull( newStateData );
        assertFalse( newStateData.isEmpty() );
        assertInstanceOf( Media.class, newStateData.get("image"));

        var newMedia = (Media)newStateData.get("image");

        assertEquals( media.getName(), newMedia.getName() );
        assertEquals( media.getId(), newMedia.getId() );
        assertEquals( media.getMimeType(), newMedia.getMimeType() );
        var imageData = media.getDataAsByteArray();
        var newImageData =  newMedia.getDataAsByteArray();

        assertEquals( imageData.length, newImageData.length );
        assertArrayEquals( imageData, newImageData );

    }


    @Test
    public void UserMessageSingleTextSerializerTest() throws Exception {
        var userMessage = UserMessage.builder()
                .text( "query text" )
                .build();

        var serializer = new SpringAIJacksonStateSerializer<>(State::new);

        var state = new State( Map.of(
                "messages", List.of(userMessage) )
        );

        var jsonString = serializer.writeDataAsString( state.data() );

        assertNotNull( jsonString );

        var newState = serializer.readDataFromString( jsonString );

        assertNotNull( newState );
        assertFalse( newState.messages().isEmpty() );
        assertEquals( 1, newState.messages().size());

        var message = newState.messages().getFirst();

        assertNotNull( message );
        assertInstanceOf( UserMessage.class, message );

        var newUserMessage = (UserMessage)message;

        assertEquals( "query text", newUserMessage.getText() );

    }

    @Test
    public void UserMessageImageSerializerTest() throws Exception {

        final var media = loadImageContentResource("/ReAct_image.png", "image/png");

        var userMessage = UserMessage.builder()
                .text( "query text" )
                .media( media )
                .build();

        assertNotNull( userMessage );

        var serializer = new SpringAIJacksonStateSerializer<>(State::new);

        var state = new State( Map.of(
                "messages", List.of(userMessage) )
        );

        var jsonString = serializer.writeDataAsString( state.data() );

        assertNotNull( jsonString );

        var newState = serializer.readDataFromString( jsonString );

        assertNotNull( newState );
        assertFalse( newState.messages().isEmpty() );
        assertEquals( 1, newState.messages().size());

        var message = newState.messages().getFirst();

        assertNotNull( message );
        assertInstanceOf( UserMessage.class, message );

        var newUserMessage = (UserMessage)message;

        assertEquals( 1, newUserMessage.getMedia().size() );

        List<Media> mediaList = newUserMessage.getMedia();

        assertInstanceOf( Media.class, mediaList.getFirst() );
        assertEquals( "query text", newUserMessage.getText() );

        var newMedia = mediaList.getFirst();

        assertEquals( media.getName(), newMedia.getName() );
        assertEquals( media.getId(), newMedia.getId() );
        assertEquals( media.getMimeType(), newMedia.getMimeType() );

        var imageData = (byte[])media.getData();
        var newImageData =  (byte[])newMedia.getData();

        assertEquals( imageData.length, newImageData.length );
        assertArrayEquals( imageData, newImageData );

    }

    private Media writeAndRead( Media media ) throws Exception {

        var userMessage = UserMessage.builder()
                .text( "query text" )
                .media( media )
                .build();

        var serializer = new SpringAIJacksonStateSerializer<>(State::new);

        var state = new State( Map.of( "messages", List.of(userMessage) ) );

        var newState = serializer.readDataFromString( serializer.writeDataAsString( state.data() ) );

        assertEquals( 1, newState.messages().size() );

        return assertInstanceOf( UserMessage.class, newState.messages().getFirst() ).getMedia().getFirst();
    }

    @Test
    public void UserMessageImageUriSerializerTest() throws Exception {

        final var uri = "https://example.com/image.png";

        final var media = Media.builder()
                .id( "image-1" )
                .mimeType( MimeType.valueOf("image/png") )
                .data( URI.create(uri) )
                .build();

        final var newMedia = writeAndRead( media );

        assertEquals( uri, newMedia.getData() );
        assertEquals( media.getName(), newMedia.getName() );
        assertEquals( media.getId(), newMedia.getId() );
        assertEquals( media.getMimeType(), newMedia.getMimeType() );
    }

    @Test
    public void UserMessageImageUrlSerializerTest() throws Exception {

        final var url = URI.create("https://example.com/image.png").toURL();

        final var media = Media.builder()
                .mimeType( MimeType.valueOf("image/png") )
                .data( url )
                .build();

        final var newMedia = writeAndRead( media );

        // compare as text: URL.equals() resolves the host name
        assertInstanceOf( URL.class, newMedia.getData() );
        assertEquals( url.toString(), newMedia.getData().toString() );
    }

    @Test
    public void readMediaBytesWrittenByPreviousVersionsTest() throws Exception {

        var serializer = new SpringAIJacksonStateSerializer<>(AgentState::new);

        var newState = serializer.readDataFromString( """
                {"image":{
                    "@type":"org.springframework.ai.content.Media",
                    "id":"image-1",
                    "name":"image",
                    "mimetype":"image/png",
                    "data":"AQID"}}
                """ );

        var media = assertInstanceOf( Media.class, newState.data().get("image") );

        assertEquals( "image-1", media.getId() );
        assertEquals( "image", media.getName() );
        assertArrayEquals( new byte[]{ 1, 2, 3 }, media.getDataAsByteArray() );
    }

}
