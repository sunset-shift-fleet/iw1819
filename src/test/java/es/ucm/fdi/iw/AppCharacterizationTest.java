package es.ucm.fdi.iw;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;

import javax.persistence.EntityManager;
import javax.persistence.TypedQuery;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.util.ReflectionTestUtils;

import es.ucm.fdi.iw.model.User;

public class AppCharacterizationTest {

	@Rule
	public TemporaryFolder tmp = new TemporaryFolder(new File("target"));

	@Test
	public void applicationIsSpringBootApplication() {
		assertNotNull(IwApplication.class.getAnnotation(SpringBootApplication.class));
	}

	@Test
	public void localDataCreatesBaseAndFolders() throws IOException {
		File base = new File(tmp.getRoot(), "base/deeper");
		LocalData ld = new LocalData(base);
		assertTrue(base.isDirectory());

		File folder = ld.getFolder("user");
		assertTrue(folder.isDirectory());
		assertEquals(new File(base, "user"), folder);

		File f = ld.getFile("photos", "1");
		assertEquals(new File(new File(base, "photos"), "1"), f);
		assertTrue(f.getParentFile().isDirectory());
		assertFalse(f.exists());
	}

	@Test
	public void localDataWithExistingFileAsBaseDoesNotThrow() throws IOException {
		File notDir = tmp.newFile("plain");
		LocalData ld = new LocalData(notDir);
		assertTrue(notDir.isFile());
		assertNotNull(ld);
	}

	@Test
	public void loginSuccessHandlerRedirectsByRole() throws Exception {
		assertEquals("admin/", redirectFor("admin,user", 5L));
		assertEquals("clase/", redirectFor("student", 6L));
		assertEquals("user/8", redirectFor("user", 8L));
	}

	private String redirectFor(String roles, long id) throws Exception {
		LoginSuccessHandler h = new LoginSuccessHandler();
		HttpSession session = mock(HttpSession.class);
		when(session.getId()).thenReturn("sid");
		EntityManager em = mock(EntityManager.class);
		@SuppressWarnings("unchecked")
		TypedQuery<User> query = mock(TypedQuery.class);
		User u = new User();
		u.setId(id);
		u.setRoles(roles);
		when(em.createNamedQuery("User.byLogin", User.class)).thenReturn(query);
		when(query.setParameter(anyString(), any())).thenReturn(query);
		when(query.getSingleResult()).thenReturn(u);
		ReflectionTestUtils.setField(h, "session", session);
		ReflectionTestUtils.setField(h, "entityManager", em);

		HttpServletRequest req = mock(HttpServletRequest.class);
		when(req.getRequestURL()).thenReturn(new StringBuffer("http://host:8080/login"));
		HttpServletResponse resp = mock(HttpServletResponse.class);
		UserDetails d = new org.springframework.security.core.userdetails.User(
				"bob", "x", AuthorityUtils.createAuthorityList("ROLE_USER"));
		h.onAuthenticationSuccess(req, resp,
				new UsernamePasswordAuthenticationToken(d, null, d.getAuthorities()));

		verify(session).setAttribute("u", u);
		verify(session).setAttribute("ws", "ws://host:8080/ws");
		ArgumentCaptor<String> c = ArgumentCaptor.forClass(String.class);
		verify(resp).sendRedirect(c.capture());
		return c.getValue();
	}
}
