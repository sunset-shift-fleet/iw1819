package es.ucm.fdi.iw.control;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import javax.persistence.EntityManager;
import javax.persistence.Query;
import javax.persistence.TypedQuery;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.springframework.core.env.Environment;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import es.ucm.fdi.iw.LocalData;
import es.ucm.fdi.iw.model.CGroup;
import es.ucm.fdi.iw.model.Question;
import es.ucm.fdi.iw.model.User;
import es.ucm.fdi.iw.model.Vote;

public class ControllersCharacterizationTest {

	@Rule
	public TemporaryFolder tmp = new TemporaryFolder(new File("target"));

	private EntityManager em;
	private HttpSession session;
	private IwSocketHandler sockets;

	@Before
	public void setUp() {
		em = mock(EntityManager.class);
		session = mock(HttpSession.class);
		sockets = mock(IwSocketHandler.class);
	}

	private static User user(long id, String login, String roles, int enabled) {
		User u = new User();
		u.setId(id);
		u.setLogin(login);
		u.setRoles(roles);
		u.setEnabled((byte) enabled);
		return u;
	}

	private ApiController api() {
		ApiController c = new ApiController();
		ReflectionTestUtils.setField(c, "entityManager", em);
		ReflectionTestUtils.setField(c, "iwSocketHandler", sockets);
		ReflectionTestUtils.setField(c, "session", session);
		return c;
	}

	private Query mockQuery(String name, List<?> rows) {
		Query q = mock(Query.class);
		when(em.createNamedQuery(name)).thenReturn(q);
		when(q.setParameter(anyString(), any())).thenReturn(q);
		when(q.getResultList()).thenReturn((List) rows);
		return q;
	}

	// ---- RootController

	@Test
	public void rootControllerReturnsViewNames() {
		RootController c = new RootController();
		assertEquals("index", c.index(new ExtendedModelMap()));
		assertEquals("chat", c.chat(new ExtendedModelMap(), null));
		assertEquals("error", c.error(new ExtendedModelMap()));
	}

	// ---- ApiController

	@Test
	public void apiStatusQueriesByGroupCode() {
		@SuppressWarnings("unchecked")
		TypedQuery<CGroup> q = mock(TypedQuery.class);
		CGroup g = new CGroup();
		when(em.createNamedQuery("CGroup.byCode", CGroup.class)).thenReturn(q);
		when(q.setParameter("groupCode", "abc")).thenReturn(q);
		when(q.getSingleResult()).thenReturn(g);
		assertSame(g, api().status(new ExtendedModelMap(), "abc"));
	}

	@Test
	public void apiExceptionKeepsMessageAndCause() {
		Throwable cause = new RuntimeException("x");
		ApiController.ApiException e = new ApiController.ApiException("msg", cause);
		assertEquals("msg", e.getMessage());
		assertSame(cause, e.getCause());
		assertNull(new ApiController.ApiException("m", null).getCause());
	}

	@Test
	public void apiVoteMarksPreviousVotesAndNotifiesParticipants() throws Exception {
		User u = user(1, "ann", "user", 1);
		CGroup g = new CGroup();
		g.setId(10);
		User peer = user(2, "peer", "user", 1);
		g.getParticipants().add(peer);
		Question qu = new Question();
		qu.setId(20);
		qu.setGroup(g);
		qu.setVotes(new ArrayList<>());
		when(session.getAttribute("u")).thenReturn(u);
		when(session.getAttribute("g")).thenReturn(g);
		when(em.find(User.class, 1L)).thenReturn(u);
		when(em.find(Question.class, 20L)).thenReturn(qu);
		Vote old = new Vote();
		old.setLast(true);
		mockQuery("Vote.lastByVoterAndQuestion", Arrays.asList(old));
		mockQuery("Vote.allLastByQuestion", Collections.<Object>singletonList(new Object[] { 1L, 40 }));

		Vote v = new Vote();
		v.setValue(40);
		Vote result = api().vote(new ExtendedModelMap(), 20L, v, session);

		assertSame(v, result);
		assertTrue(v.isLast());
		assertEquals(false, old.isLast());
		assertSame(u, v.getVoter());
		assertSame(qu, v.getQuestion());
		assertNotNull(v.getTime());
		assertTrue(qu.getVotes().contains(v));
		verify(em).persist(v);
		verify(sockets).sendText("peer", "{\"vote\": {\"q_20\": {\"1\": 40}}}");
	}

	@Test
	public void apiVoteOutOfGroupIsRejected() throws Exception {
		User u = user(1, "ann", "user", 1);
		CGroup mine = new CGroup();
		mine.setId(10);
		CGroup other = new CGroup();
		other.setId(11);
		Question qu = new Question();
		qu.setId(20);
		qu.setGroup(other);
		when(session.getAttribute("u")).thenReturn(u);
		when(session.getAttribute("g")).thenReturn(mine);
		when(em.find(User.class, 1L)).thenReturn(u);
		when(em.find(Question.class, 20L)).thenReturn(qu);
		try {
			api().vote(new ExtendedModelMap(), 20L, new Vote(), session);
			fail();
		} catch (ApiController.ApiException e) {
			assertEquals("Tried to vote on out-of-group question", e.getMessage());
		}
		verify(em, never()).persist(any());
	}

	@Test
	public void apiVoteByDisabledUserInvalidatesSession() throws Exception {
		User u = user(1, "ann", "user", 0);
		when(session.getAttribute("u")).thenReturn(u);
		when(em.find(User.class, 1L)).thenReturn(u);
		try {
			api().vote(new ExtendedModelMap(), 20L, new Vote(), session);
			fail();
		} catch (ApiController.ApiException e) {
			assertEquals("User has been disabled", e.getMessage());
		}
		verify(session).invalidate();
	}

	@Test
	public void apiDeleteByOtherNonAdminIsForbidden() {
		User u = user(1, "ann", "user", 1);
		User author = user(2, "bob", "user", 1);
		Question qu = new Question();
		qu.setAuthor(author);
		when(session.getAttribute("u")).thenReturn(u);
		when(em.find(User.class, 1L)).thenReturn(u);
		when(em.find(Question.class, 5L)).thenReturn(qu);
		HttpServletResponse resp = mock(HttpServletResponse.class);
		String r = api().delete(new ExtendedModelMap(), 5L, resp);
		assertEquals("no es tu pregunta para borrarla, ni eres admin", r);
		verify(resp).setStatus(HttpServletResponse.SC_FORBIDDEN);
		verify(em, never()).remove(any());
	}

	@Test
	public void apiDeleteByAdminRemovesAndNotifies() {
		User admin = user(1, "root", "admin", 1);
		User author = user(2, "bob", "user", 1);
		CGroup g = new CGroup();
		g.getParticipants().add(author);
		Question qu = new Question();
		qu.setAuthor(author);
		qu.setGroup(g);
		when(session.getAttribute("u")).thenReturn(admin);
		when(em.find(User.class, 1L)).thenReturn(admin);
		when(em.find(Question.class, 5L)).thenReturn(qu);
		HttpServletResponse resp = mock(HttpServletResponse.class);
		assertEquals("hecho", api().delete(new ExtendedModelMap(), 5L, resp));
		verify(resp).setStatus(HttpServletResponse.SC_ACCEPTED);
		verify(em).remove(qu);
		verify(sockets).sendText("bob", "{\"deletion\": 5}");
	}

	@Test
	public void apiDeleteByDisabledUserInvalidatesSession() {
		User u = user(1, "ann", "user", 0);
		when(session.getAttribute("u")).thenReturn(u);
		when(em.find(User.class, 1L)).thenReturn(u);
		try {
			api().delete(new ExtendedModelMap(), 5L, mock(HttpServletResponse.class));
			fail();
		} catch (ApiController.ApiException e) {
			assertEquals("User has been disabled", e.getMessage());
		}
		verify(session).invalidate();
	}

	@Test
	public void apiAskEscapesHtmlAndNotifiesGroup() throws Exception {
		User u = user(1, "ann", "user", 1);
		CGroup g = new CGroup();
		g.setId(10);
		g.getParticipants().add(user(2, "peer", "user", 1));
		when(session.getAttribute("u")).thenReturn(u);
		when(session.getAttribute("g")).thenReturn(g);
		when(em.find(User.class, 1L)).thenReturn(u);
		when(em.find(CGroup.class, 10L)).thenReturn(g);

		Question q = new Question();
		q.setText("<b>hi & bye</b>");
		Question r = api().ask(new ExtendedModelMap(), q);

		assertSame(q, r);
		assertEquals("&lt;b&gt;hi &amp; bye&lt;/b&gt;", r.getText());
		assertSame(u, r.getAuthor());
		assertSame(g, r.getGroup());
		assertNotNull(r.getTime());
		assertTrue(g.getQuestions().contains(q));
		assertTrue(u.getQuestions().contains(q));
		verify(em).persist(q);
		verify(sockets).sendText(org.mockito.ArgumentMatchers.eq("peer"), startsWith("{\"question\": {"));
	}

	@Test
	public void apiAskByDisabledUserInvalidatesSession() throws Exception {
		User u = user(1, "ann", "user", 0);
		when(session.getAttribute("u")).thenReturn(u);
		when(em.find(User.class, 1L)).thenReturn(u);
		try {
			api().ask(new ExtendedModelMap(), new Question());
			fail();
		} catch (ApiController.ApiException e) {
			assertEquals("User has been disabled", e.getMessage());
		}
		verify(session).invalidate();
	}

	// ---- ClassController

	@Test
	public void classIndexSplitsPollsFromQuestionsAndStripsQuotes() {
		ClassController c = new ClassController();
		ReflectionTestUtils.setField(c, "entityManager", em);
		CGroup g = new CGroup();
		g.setId(3);
		Question poll = new Question();
		poll.setId(1);
		poll.setPoll(true);
		Question ask = new Question();
		ask.setId(2);
		g.getQuestions().add(poll);
		g.getQuestions().add(ask);
		when(session.getAttribute("g")).thenReturn(g);
		when(session.getAttribute("u")).thenReturn(user(1, "a", "student", 1));
		when(em.find(CGroup.class, 3L)).thenReturn(g);
		mockQuery("Vote.allLastByQuestion", Collections.emptyList());

		Model m = new ExtendedModelMap();
		assertEquals("clase", c.index(m, null, session));
		assertEquals(Arrays.asList(poll), m.asMap().get("polling"));
		assertEquals(Arrays.asList(ask), m.asMap().get("asking"));
		assertEquals("{vote: {q_1: {},q_2: {}}}", m.asMap().get("votes"));
	}

	// ---- AdminController

	@Test
	public void adminIndexBuildsCountMaps() {
		AdminController c = new AdminController();
		Environment env = mock(Environment.class);
		when(env.getActiveProfiles()).thenReturn(new String[] { "default" });
		when(env.getProperty("es.ucm.fdi.base-path")).thenReturn("/base");
		ReflectionTestUtils.setField(c, "entityManager", em);
		ReflectionTestUtils.setField(c, "env", env);

		Query users = mock(Query.class);
		Query groups = mock(Query.class);
		List<Object> u = Arrays.<Object>asList(user(1, "a", "user", 1));
		when(em.createQuery("SELECT u FROM User u")).thenReturn(users);
		when(users.getResultList()).thenReturn(u);
		when(em.createQuery("SELECT g FROM CGroup g")).thenReturn(groups);
		when(groups.getResultList()).thenReturn(Collections.emptyList());
		mockQuery("Question.count", Collections.<Object>singletonList(new Object[] { 1L, 4L }));
		mockQuery("Vote.count", Collections.emptyList());
		Object[] row = new Object[] { 9L, 2L, 3L };
		mockQuery("CGroup.activity", Collections.<Object>singletonList(row));

		Model m = new ExtendedModelMap();
		assertEquals("admin", c.index(m));
		Map<String, Object> map = m.asMap();
		assertEquals("/base", map.get("basePath"));
		assertEquals("default", ((String[]) map.get("activeProfiles"))[0]);
		assertEquals(u, map.get("users"));
		assertEquals(4L, ((Map<?, ?>) map.get("questionCount")).get(1L));
		assertTrue(((Map<?, ?>) map.get("voteCount")).isEmpty());
		assertSame(row, ((Map<?, ?>) map.get("groupActivity")).get(9L));
	}

	// ---- UserController

	private UserController users(File base, PasswordEncoder enc) {
		UserController c = new UserController();
		ReflectionTestUtils.setField(c, "entityManager", em);
		ReflectionTestUtils.setField(c, "localData", new LocalData(base));
		ReflectionTestUtils.setField(c, "passwordEncoder", enc);
		return c;
	}

	@Test
	public void userGetAddsUserToModel() {
		User target = user(4, "t", "user", 1);
		when(em.find(User.class, 4L)).thenReturn(target);
		Model m = new ExtendedModelMap();
		assertEquals("user", users(tmp.getRoot(), null).getUser(4, m, session));
		assertSame(target, m.asMap().get("user"));
	}

	@Test
	public void userPostBySelfUpdatesLoginAndEncodesPassword() {
		PasswordEncoder enc = mock(PasswordEncoder.class);
		when(enc.encode("newpw")).thenReturn("ENC");
		User target = user(4, "old", "user", 1);
		when(em.find(User.class, 4L)).thenReturn(target);
		when(session.getAttribute("u")).thenReturn(user(4, "old", "user", 1));
		User edited = new User();
		edited.setLogin("new");
		edited.setPassword("newpw");
		assertEquals("user", users(tmp.getRoot(), enc)
				.postUser(4, edited, "newpw", new ExtendedModelMap(), session));
		assertEquals("new", target.getLogin());
		assertEquals("ENC", target.getPassword());
	}

	@Test
	public void userPostWithMismatchedPasswordKeepsPassword() {
		PasswordEncoder enc = mock(PasswordEncoder.class);
		User target = user(4, "old", "user", 1);
		target.setPassword("keep");
		when(em.find(User.class, 4L)).thenReturn(target);
		when(session.getAttribute("u")).thenReturn(user(4, "old", "user", 1));
		User edited = new User();
		edited.setLogin("new");
		edited.setPassword("a");
		users(tmp.getRoot(), enc).postUser(4, edited, "b", new ExtendedModelMap(), session);
		assertEquals("keep", target.getPassword());
		assertEquals("new", target.getLogin());
	}

	@Test
	public void userPostByOtherNonAdminChangesNothing() {
		User target = user(4, "old", "user", 1);
		when(em.find(User.class, 4L)).thenReturn(target);
		when(session.getAttribute("u")).thenReturn(user(5, "x", "user", 1));
		User edited = new User();
		edited.setLogin("hacked");
		assertEquals("user", users(tmp.getRoot(), null)
				.postUser(4, edited, null, new ExtendedModelMap(), session));
		assertEquals("old", target.getLogin());
	}

	@Test
	public void userPhotoServesStoredFileOrDefault() throws Exception {
		File base = new File(tmp.getRoot(), "data");
		UserController c = users(base, null);
		File f = new File(base, "user/4");
		f.getParentFile().mkdirs();
		try (FileOutputStream o = new FileOutputStream(f)) {
			o.write(new byte[] { 1, 2, 3 });
		}
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		StreamingResponseBody b = c.getPhoto(4, new ExtendedModelMap());
		b.writeTo(out);
		assertTrue(Arrays.equals(new byte[] { 1, 2, 3 }, out.toByteArray()));

		out = new ByteArrayOutputStream();
		c.getPhoto(99, new ExtendedModelMap()).writeTo(out);
		assertTrue(out.size() > 0);
	}

	@Test
	public void userPostPhotoStoresBytesOnlyForSelfOrAdmin() throws Exception {
		File base = new File(tmp.getRoot(), "data2");
		UserController c = users(base, null);
		User target = user(4, "t", "user", 1);
		when(em.find(User.class, 4L)).thenReturn(target);
		MockMultipartFile photo = new MockMultipartFile("photo", new byte[] { 9, 8 });

		when(session.getAttribute("u")).thenReturn(user(5, "x", "user", 1));
		assertEquals("user", c.postPhoto(photo, "4", new ExtendedModelMap(), session));
		assertTrue(!new File(base, "user/4").exists());

		when(session.getAttribute("u")).thenReturn(user(4, "t", "user", 1));
		assertEquals("user", c.postPhoto(photo, "4", new ExtendedModelMap(), session));
		assertEquals(2L, new File(base, "user/4").length());

		when(session.getAttribute("u")).thenReturn(user(5, "root", "admin", 1));
		MockMultipartFile empty = new MockMultipartFile("photo", new byte[0]);
		assertEquals("user", c.postPhoto(empty, "4", new ExtendedModelMap(), session));
		assertEquals(2L, new File(base, "user/4").length());
	}
}
