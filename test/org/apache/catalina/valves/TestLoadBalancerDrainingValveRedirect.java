/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.catalina.valves;

import jakarta.servlet.ServletContext;
import jakarta.servlet.SessionCookieConfig;
import jakarta.servlet.http.Cookie;

import org.junit.Test;

import org.apache.catalina.Context;
import org.apache.catalina.Valve;
import org.apache.catalina.connector.Request;
import org.apache.catalina.connector.Response;
import org.apache.catalina.core.StandardPipeline;
import org.easymock.EasyMock;
import org.easymock.IMocksControl;

/*
 * The redirect issued while draining must stay on the current host. A request URI with multiple leading '/'
 * characters (possibly hidden behind a ;jsessionid path parameter) must not produce a protocol-relative Location
 * header that points to another host.
 */
public class TestLoadBalancerDrainingValveRedirect {

    @Test
    public void testNormalUri() throws Exception {
        doTest("/test/path", "/test/path");
    }

    @Test
    public void testLeadingDoubleSlash() throws Exception {
        doTest("//evil.example.com/path", "/evil.example.com/path");
    }

    @Test
    public void testLeadingManySlashes() throws Exception {
        doTest("////evil.example.com/path", "/evil.example.com/path");
    }

    @Test
    public void testOnlySlashes() throws Exception {
        doTest("///", "/");
    }

    @Test
    public void testLeadingSlashBackslash() throws Exception {
        doTest("/\\evil.example.com/path", "/evil.example.com/path");
    }

    @Test
    public void testLeadingBackslashSlash() throws Exception {
        doTest("\\/evil.example.com/path", "/evil.example.com/path");
    }

    @Test
    public void testLeadingBackslashes() throws Exception {
        doTest("\\\\evil.example.com/path", "/evil.example.com/path");
    }

    @Test
    public void testSessionIdHidesSlashBackslash() throws Exception {
        doTest("/;jsessionid=cafebabe/\\evil.example.com/path", "/evil.example.com/path");
    }

    @Test
    public void testSessionIdHidesDoubleSlash() throws Exception {
        doTest("/;jsessionid=cafebabe//evil.example.com/path", "/evil.example.com/path");
    }

    @Test
    public void testSessionIdRemovedOnlyFromSegment() throws Exception {
        doTest("/foo;jsessionid=cafebabe/bar", "/foo/bar");
    }


    private void doTest(String requestURI, String expectedLocation) throws Exception {
        IMocksControl control = EasyMock.createNiceControl();
        ServletContext servletContext = control.createMock(ServletContext.class);
        Context ctx = control.createMock(Context.class);
        Request request = control.createMock(Request.class);
        Response response = control.createMock(Response.class);
        Valve next = control.createMock(Valve.class);
        SessionCookieConfig cookieConfig = control.createMock(SessionCookieConfig.class);

        // Valve.init requires all of this stuff
        EasyMock.expect(ctx.getMBeanKeyProperties()).andStubReturn("");
        EasyMock.expect(ctx.getName()).andStubReturn("");
        EasyMock.expect(ctx.getPipeline()).andStubReturn(new StandardPipeline());
        EasyMock.expect(ctx.getDomain()).andStubReturn("foo");
        EasyMock.expect(ctx.getLogger())
                .andStubReturn(org.apache.juli.logging.LogFactory.getLog(LoadBalancerDrainingValve.class));
        EasyMock.expect(ctx.getServletContext()).andStubReturn(servletContext);
        // Default session cookie / path parameter names
        EasyMock.expect(servletContext.getSessionCookieConfig()).andStubReturn(cookieConfig);

        // Draining, no valid session, no cookies
        EasyMock.expect(request.getAttribute(LoadBalancerDrainingValve.ATTRIBUTE_KEY_JK_LB_ACTIVATION))
                .andStubReturn("DIS");
        EasyMock.expect(Boolean.valueOf(request.isRequestedSessionIdValid())).andStubReturn(Boolean.FALSE);
        EasyMock.expect(request.getCookies()).andStubReturn(new Cookie[0]);
        EasyMock.expect(request.getContext()).andStubReturn(ctx);
        EasyMock.expect(request.getRequestURI()).andStubReturn(requestURI);
        EasyMock.expect(request.getQueryString()).andStubReturn(null);

        // The redirect that must be issued
        response.setHeader("Location", expectedLocation);
        EasyMock.expectLastCall().once();
        response.setStatus(307);
        EasyMock.expectLastCall().once();

        control.replay();

        LoadBalancerDrainingValve valve = new LoadBalancerDrainingValve();
        valve.setContainer(ctx);
        valve.init();
        valve.setNext(next);

        valve.invoke(request, response);

        control.verify();
    }
}
