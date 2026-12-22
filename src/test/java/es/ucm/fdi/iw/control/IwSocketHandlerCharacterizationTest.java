package es.ucm.fdi.iw.control;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.security.Principal;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;

public class IwSocketHandlerCharacterizationTest {

	private IwSocketHandler h;
	private WebSocketSession alice;
	private WebSocketSession bob;

	private static WebSocketSession sessionFor(String name) {
		WebSocketSession s = mock(WebSocketSession.class);
		Principal p = mock(Principal.class);
		when(p.getName()).thenReturn(name);
		when(s.getPrincipal()).thenReturn(p);
		return s;
	}

	private static String lastPayload(WebSocketSession s) throws IOException {
		ArgumentCaptor<WebSocketMessage> c = ArgumentCaptor.forClass(WebSocketMessage.class);
		verify(s).sendMessage(c.capture());
		return (String) c.getValue().getPayload();
	}

	@Before
	public void setUp() throws Exception {
		h = new IwSocketHandler();
		alice = sessionFor("ct_alice");
		bob = sessionFor("ct_bob");
		h.afterConnectionEstablished(alice);
		h.afterConnectionEstablished(bob);
	}

	@After
	public void tearDown() throws Exception {
		h.afterConnectionClosed(alice, CloseStatus.NORMAL);
		h.afterConnectionClosed(bob, CloseStatus.NORMAL);
	}

	@Test
	public void socketHolderExposesSocket() {
		WebSocketSession s = mock(WebSocketSession.class);
		assertSame(s, new IwSocketHandler.SocketHolder(s).getSocket());
	}

	@Test
	public void sendTextToConnectedUser() throws Exception {
		assertTrue(h.sendText("ct_bob", "hello"));
		assertEquals("hello", lastPayload(bob));
	}

	@Test
	public void sendTextToUnknownUserReturnsFalse() {
		assertFalse(h.sendText("ct_nobody", "hello"));
	}

	@Test
	public void sendTextFailureReturnsFalse() throws Exception {
		doThrow(new IOException("boom")).when(bob).sendMessage(any());
		assertFalse(h.sendText("ct_bob", "hello"));
	}

	@Test
	public void directMessageIsPrefixedWithSender() throws Exception {
		h.handleTextMessage(alice, new TextMessage("@ct_bob hi there"));
		assertEquals("ct_alice: hi there", lastPayload(bob));
		verify(alice, never()).sendMessage(any());
	}

	@Test
	public void messageWithoutAtIsIgnored() throws Exception {
		h.handleTextMessage(alice, new TextMessage("hello"));
		verify(bob, never()).sendMessage(any());
	}

	@Test
	public void messageToUnknownDestinationIsDropped() throws Exception {
		h.handleTextMessage(alice, new TextMessage("@ct_zed hi"));
		verify(bob, never()).sendMessage(any());
	}

	@Test
	public void atMessageWithoutSpaceThrows() {
		try {
			h.handleTextMessage(alice, new TextMessage("@ct_bob"));
			fail();
		} catch (StringIndexOutOfBoundsException expected) {
			// current behaviour
		}
	}

	@Test
	public void closedUserNoLongerReceives() throws Exception {
		h.afterConnectionClosed(bob, CloseStatus.NORMAL);
		assertFalse(h.sendText("ct_bob", "x"));
	}
}
