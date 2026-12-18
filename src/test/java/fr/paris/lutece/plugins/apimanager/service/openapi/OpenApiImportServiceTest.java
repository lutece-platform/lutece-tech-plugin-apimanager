/*
 * Copyright (c) 2002-2026, City of Paris
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 *
 *  1. Redistributions of source code must retain the above copyright notice
 *     and the following disclaimer.
 *
 *  2. Redistributions in binary form must reproduce the above copyright notice
 *     and the following disclaimer in the documentation and/or other materials
 *     provided with the distribution.
 *
 *  3. Neither the name of 'Mairie de Paris' nor 'Lutece' nor the names of its
 *     contributors may be used to endorse or promote products derived from
 *     this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 *
 * License 1.0
 */
package fr.paris.lutece.plugins.apimanager.service.openapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import fr.paris.lutece.plugins.apimanager.business.api.Api;
import fr.paris.lutece.plugins.apimanager.business.environement.Environement;
import fr.paris.lutece.plugins.apimanager.business.plan.Plan;
import fr.paris.lutece.plugins.apimanager.business.resource.Resource;
import fr.paris.lutece.plugins.apimanager.business.resource.ResourceRewriteUrl;
import fr.paris.lutece.plugins.apimanager.business.resource.ResourceRewriteUrlTypeEnum;
import fr.paris.lutece.plugins.apimanager.service.openapi.OpenApiImportService.Analysis;
import fr.paris.lutece.plugins.apimanager.service.openapi.OpenApiImportService.OperationResult;
import fr.paris.lutece.plugins.apimanager.service.openapi.OpenApiImportService.ResourceProposal;
import fr.paris.lutece.plugins.apimanager.service.openapi.OpenApiImportService.Status;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.Before;
import org.junit.Test;

/**
 * Import of an OpenAPI document: reading, translation, groupings and comparison with the configuration, on the cases of LuteceAI.
 */
public class OpenApiImportServiceTest
{
    private static final String BACKEND = "/luteceai/rest/platform/agent/api/";

    // the case of LuteceAI (18/12/2026): under /common, SSE operations with their own routes, every other path by one REST prefix route
    private static final String SPEC = "{\"openapi\":\"3.0.1\",\"servers\":[{\"url\":\"http://backend:8080/luteceai/rest\"}],\"paths\":{"
            + "\"/platform/agent/api/common\":{\"get\":{\"operationId\":\"listCommon\"},\"post\":{\"operationId\":\"createCommon\"}},"
            + "\"/platform/agent/api/common/{id}\":{\"get\":{\"operationId\":\"getCommon\",\"parameters\":[{\"in\":\"path\",\"name\":\"id\",\"schema\":{\"type\":\"integer\"}}]},"
            + "\"delete\":{\"operationId\":\"deleteCommon\",\"parameters\":[{\"in\":\"path\",\"name\":\"id\",\"schema\":{\"type\":\"integer\"}}]}},"
            + "\"/platform/agent/api/common/ma/route/sse/{id}/coucou\":{\"get\":{\"operationId\":\"coucou\",\"parameters\":[{\"in\":\"path\",\"name\":\"id\",\"schema\":{\"type\":\"string\"}}],"
            + "\"responses\":{\"default\":{\"content\":{\"text/event-stream\":{}}}}}},"
            + "\"/platform/agent/api/message/{message_id}/feedback\":{\"post\":{\"operationId\":\"createMessageFeedback\",\"parameters\":[{\"in\":\"path\",\"name\":\"message_id\",\"schema\":{\"type\":\"integer\",\"format\":\"int32\"}}]}},"
            + "\"/platform/agent/api/stream/{stream_id}/events\":{\"get\":{\"operationId\":\"streamEvents\",\"parameters\":[{\"in\":\"path\",\"name\":\"stream_id\",\"schema\":{\"type\":\"string\",\"format\":\"uuid\"}}]}},"
            + "\"/platform/agent/api/sessions/{session_id}/ports/{port}{path}\":{\"get\":{\"operationId\":\"proxyPort\",\"parameters\":[{\"in\":\"path\",\"name\":\"session_id\",\"schema\":{\"type\":\"string\"}},"
            + "{\"in\":\"path\",\"name\":\"port\",\"schema\":{\"type\":\"integer\"}}]},\"head\":{\"operationId\":\"headPort\"}},"
            + "\"/platform/agent/admin/reindex\":{\"post\":{\"operationId\":\"reindex\"}}}}";

    private final OpenApiImportService _service = OpenApiImportService.getInstance( );
    private Map<String, Object> _spec;
    private Api _api;
    private Environement _environment;
    private Plan _rest;
    private Plan _sse;

    @Before
    public void setUp( ) throws Exception
    {
        _spec = new ObjectMapper( ).readValue( SPEC, new TypeReference<Map<String, Object>>( )
        {
        } );
        _api = new Api( );
        _api.setPath( "/luteceai" );
        _api.setVersion( "0.1" );
        _environment = new Environement( );
        _environment.setName( "DEV" );
        _rest = plan( "rest", OpenApiImportService.TEMPLATE_REST );
        _sse = plan( "sse", OpenApiImportService.TEMPLATE_SSE );
    }

    @Test
    public void readsTheOperationsUnderTheBasePath( )
    {
        final List<OpenApiOperation> operations = OpenApiReader.read( _spec, "/platform/agent/api/" );
        assertEquals( List.of( "GET /common", "POST /common", "GET /common/{id}", "DELETE /common/{id}", "GET /common/ma/route/sse/{id}/coucou",
                "POST /message/{message_id}/feedback", "GET /stream/{stream_id}/events", "GET /sessions/{session_id}/ports/{port}{path}",
                "HEAD /sessions/{session_id}/ports/{port}{path}" ), keys( operations ) );
        assertTrue( operations.get( 4 ).isSse( ) );
        assertFalse( operations.get( 0 ).isSse( ) );
        assertEquals( BACKEND, OpenApiReader.getBackendBasePath( _spec, "/platform/agent/api" ) );
        assertEquals( "/luteceai/rest/", OpenApiReader.getBackendBasePath( _spec, "" ) );
        assertEquals( 10, OpenApiReader.read( _spec, "" ).size( ) );
    }

    @Test
    public void translatesEachOperationIntoAResource( )
    {
        final List<String> warnings = new ArrayList<>( );
        final List<ResourceProposal> proposals = translate( warnings );
        final Map<String, Resource> byName = proposals.stream( ).map( ResourceProposal::getResource ).collect( Collectors.toMap( Resource::getName, r -> r ) );

        // no parameter: EXACT, rewrite of its own path
        final Resource list = byName.get( "list-common" );
        assertEquals( "EXACT", list.getMatcherType( ) );
        assertEquals( "common", list.getPath( ) );
        assertEquals( "common", list.getRewriteUrl( ).getValue( ) );
        assertEquals( BACKEND + "common", list.getRewriteUrl( ).getTarget( ) );
        assertEquals( ResourceRewriteUrlTypeEnum.REPLACE_PREFIX, list.getRewriteUrl( ).getType( ) );

        // integer parameter: [0-9]+, ended by $, rewrite of the literal start
        final Resource feedback = byName.get( "create-message-feedback" );
        assertEquals( "REGEX", feedback.getMatcherType( ) );
        assertEquals( "message/[0-9]+/feedback$", feedback.getPath( ) );
        assertEquals( "message/", feedback.getRewriteUrl( ).getValue( ) );
        assertEquals( BACKEND + "message/", feedback.getRewriteUrl( ).getTarget( ) );

        // uuid, string, parameter not described (swagger drops {path: (/.*)?}), HEAD not supported
        assertEquals( "stream/[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}/events$", byName.get( "stream-events" ).getPath( ) );
        assertEquals( "sessions/[^/]+/ports/[0-9]+.*$", byName.get( "proxy-port" ).getPath( ) );
        assertTrue( warnings.stream( ).anyMatch( w -> w.contains( "{path}" ) ) );
        assertTrue( warnings.stream( ).anyMatch( w -> w.startsWith( "HEAD " ) ) );
        assertFalse( byName.containsKey( "head-port" ) );
        assertTrue( proposals.stream( ).filter( p -> p.getResource( ).getName( ).equals( "coucou" ) ).findFirst( ).get( ).isSse( ) );
    }

    @Test
    public void namesAreUniqueInTheEnvironment( )
    {
        final Set<String> taken = new HashSet<>( Set.of( "list-common" ) );
        final List<ResourceProposal> proposals = _service.translate( OpenApiReader.read( _spec, "/platform/agent/api" ).subList( 0, 1 ), _api,
                _environment, BACKEND, taken, new ArrayList<>( ) );
        assertEquals( "list-common-2", proposals.get( 0 ).getResource( ).getName( ) );
        assertTrue( taken.contains( "list-common-2" ) );
    }

    @Test
    public void groupsTheMethodsOfOnePath( )
    {
        final List<ResourceProposal> grouped = _service.groupVerbs( translate( new ArrayList<>( ) ) );
        final Resource common = grouped.stream( ).map( ResourceProposal::getResource ).filter( r -> r.getPath( ).equals( "common" ) ).findFirst( ).get( );
        assertEquals( "GET,POST", common.getVerbsAsString( ) );
        final Resource item = grouped.stream( ).map( ResourceProposal::getResource ).filter( r -> r.getPath( ).equals( "common/[0-9]+$" ) ).findFirst( ).get( );
        assertEquals( "GET,DELETE", item.getVerbsAsString( ) );
        assertEquals( 6, grouped.size( ) );
    }

    @Test
    public void oneRestRouteUnderAPrefixTheSseOperationsApart( )
    {
        final List<ResourceProposal> grouped = _service.groupUnderPrefix( translate( new ArrayList<>( ) ), "/common/", BACKEND );
        final ResourceProposal prefix = grouped.stream( ).filter( p -> p.getResource( ).getPath( ).equals( "common(/.*)?$" ) ).findFirst( ).get( );
        assertEquals( "REGEX", prefix.getResource( ).getMatcherType( ) );
        assertEquals( "GET,POST,DELETE", prefix.getResource( ).getVerbsAsString( ) );
        assertEquals( 4, prefix.getOperations( ).size( ) );
        assertEquals( "common", prefix.getResource( ).getRewriteUrl( ).getValue( ) );
        assertEquals( BACKEND + "common", prefix.getResource( ).getRewriteUrl( ).getTarget( ) );
        // the SSE operation keeps its route
        assertTrue( grouped.stream( ).anyMatch( p -> p.isSse( ) && p.getResource( ).getPath( ).startsWith( "common/ma/route/sse/" ) ) );
        assertEquals( 5, grouped.size( ) );
        // a prefix that takes nothing changes nothing
        assertEquals( 8, _service.groupUnderPrefix( translate( new ArrayList<>( ) ), "nothing", BACKEND ).size( ) );
    }

    @Test
    public void theImportedConfigurationServesEachOperationOnce( )
    {
        final List<ResourceProposal> proposals = _service.groupUnderPrefix( translate( new ArrayList<>( ) ), "common", BACKEND );
        final List<Resource> resources = proposals.stream( ).map( p -> withPlan( p.getResource( ), p.isSse( ) ? _sse : _rest ) ).collect( Collectors.toList( ) );
        // every operation the APIM can route (HEAD is not a method of the APIM), the undescribed {path} included
        final List<OpenApiOperation> all = OpenApiReader.read( _spec, "/platform/agent/api" ).stream( ).filter( o -> !"HEAD".equals( o.getMethod( ) ) )
                .collect( Collectors.toList( ) );
        final Analysis analysis = _service.analyze( all, resources, _api, BACKEND );
        assertTrue( describe( analysis ), analysis.isComplete( ) );
        // the SSE route is tested before the prefix that also takes its path
        final OperationResult coucou = result( analysis, "GET /common/ma/route/sse/{id}/coucou" );
        assertEquals( "coucou", coucou.getResource( ).getName( ) );
        assertEquals( 1, coucou.getOthers( ).size( ) );
        assertEquals( BACKEND + "common/ma/route/sse/abc/coucou", coucou.getSentPath( ) );
    }

    @Test
    public void comparesWithTheConfiguration( )
    {
        // configured by hand: the prefix as STARTS_WITH without DELETE, the feedback route on a UUID, the SSE operation left to the prefix
        final Resource prefix = configured( "common", "GET,POST", "STARTS_WITH", "common", "common", BACKEND + "common", _rest );
        final Resource feedback = configured( "bots-feedback", "POST", "REGEX", "message/" + "[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}/feedback",
                "message/", BACKEND + "message/", _rest );
        final Resource stream = configured( "stream", "GET", "REGEX", "stream/[^/]+/events$", "stream/", "/elsewhere/stream/", _rest );
        final Analysis analysis = _service.analyze( operations( ), List.of( prefix, feedback, stream ), _api, BACKEND );

        assertEquals( Status.SERVED, result( analysis, "GET /common/{id}" ).getStatus( ) );
        assertEquals( Status.MISSING_VERB, result( analysis, "DELETE /common/{id}" ).getStatus( ) );
        assertEquals( "common", result( analysis, "DELETE /common/{id}" ).getResource( ).getName( ) );
        assertEquals( Status.OTHER_POLICY, result( analysis, "GET /common/ma/route/sse/{id}/coucou" ).getStatus( ) );
        assertEquals( Status.NOT_SERVED, result( analysis, "POST /message/{message_id}/feedback" ).getStatus( ) );
        assertNull( result( analysis, "POST /message/{message_id}/feedback" ).getResource( ) );
        assertEquals( Status.WRONG_BACKEND, result( analysis, "GET /stream/{stream_id}/events" ).getStatus( ) );
        assertEquals( "/elsewhere/stream/" + GatewayRoutes.SAMPLE_UUID + "/events", result( analysis, "GET /stream/{stream_id}/events" ).getSentPath( ) );
        // the UUID feedback route serves nothing: message_id is an integer in the spec
        assertEquals( List.of( "bots-feedback" ), analysis.getUnused( ).stream( ).map( Resource::getName ).collect( Collectors.toList( ) ) );
        assertFalse( analysis.isComplete( ) );
    }

    @Test
    public void followsTheGatewayRules( )
    {
        final Resource regexPrefix = configured( "p", "GET", "REGEX", "common(/.*)?$", "common", BACKEND + "common", _rest );
        assertTrue( GatewayRoutes.pathMatches( regexPrefix, "/luteceai/0.1/common" ) );
        assertTrue( GatewayRoutes.pathMatches( regexPrefix, "/luteceai/0.1/common/x/y" ) );
        assertFalse( GatewayRoutes.pathMatches( regexPrefix, "/luteceai/0.1/commonx" ) );
        final Resource startsWith = configured( "s", "GET", "STARTS_WITH", "common", "common", BACKEND + "common", _rest );
        assertTrue( GatewayRoutes.pathMatches( startsWith, "/luteceai/0.1/commonx" ) );
        // REGEX searched without anchoring: without $ the route takes a longer path
        final Resource unanchored = configured( "u", "GET", "REGEX", "sse/[^/]+/coucou", "sse/", BACKEND + "sse/", _sse );
        assertTrue( GatewayRoutes.pathMatches( unanchored, "/luteceai/0.1/sse/1/coucou/autre" ) );
        // REGEX_PATH: the value (after the prefix of the API, as generated) on the whole path, $n in the target
        final Resource regexPath = configured( "r", "POST", "REGEX", "pipelines/[0-9]+/execute$", "(pipelines/)([0-9]+)(/execute)", "/luteceai/rest/x/$2/run",
                _rest );
        regexPath.getRewriteUrl( ).setType( ResourceRewriteUrlTypeEnum.REGEX_PATH );
        assertEquals( "/luteceai/rest/x/7/run", GatewayRoutes.rewrite( regexPath, "/luteceai/0.1/pipelines/7/execute" ) );
        // an expression that does not match the whole path leaves it unchanged
        assertEquals( "/luteceai/0.1/pipelines/7/execute/more", GatewayRoutes.rewrite( regexPath, "/luteceai/0.1/pipelines/7/execute/more" ) );
    }

    @Test
    public void proposesThePlansOfTheEnvironmentByTemplate( )
    {
        final Plan otherEnv = plan( "rest-rec", OpenApiImportService.TEMPLATE_REST );
        otherEnv.getAvailableEnvironments( ).clear( );
        otherEnv.getAvailableEnvironments( ).add( "REC" );
        final List<Plan> plans = List.of( _rest, _sse, otherEnv );
        assertEquals( List.of( _sse ), _service.candidatePlans( plans, _environment, true ) );
        assertEquals( List.of( _rest ), _service.candidatePlans( plans, _environment, false ) );
    }

    /**
     * The real spec of LuteceAI (generated by swagger-core, not stored in this repository): run with
     * -Dopenapi.luteceai=/path/to/openapi-luteceai-bot.json
     */
    @Test
    public void importsTheSpecOfLuteceAi( ) throws Exception
    {
        final String file = System.getProperty( "openapi.luteceai" );
        assumeTrue( file != null && new File( file ).isFile( ) );
        final Map<String, Object> spec = new ObjectMapper( ).readValue( new File( file ), new TypeReference<Map<String, Object>>( )
        {
        } );
        final String backend = OpenApiReader.getBackendBasePath( spec, "" );
        final List<OpenApiOperation> operations = OpenApiReader.read( spec, "" );
        final List<String> warnings = new ArrayList<>( );
        final List<ResourceProposal> raw = _service.translate( operations, _api, _environment, backend, new HashSet<>( ), warnings );
        final List<ResourceProposal> grouped = _service.groupVerbs( raw );
        assertEquals( 126, operations.size( ) );
        assertEquals( 126, raw.size( ) );
        assertEquals( 87, grouped.size( ) );
        assertEquals( 4, warnings.size( ) );
        final List<Resource> resources = grouped.stream( ).map( p -> withPlan( p.getResource( ), p.isSse( ) ? _sse : _rest ) ).collect( Collectors.toList( ) );
        final Analysis analysis = _service.analyze( operations, resources, _api, backend );
        assertTrue( describe( analysis ), analysis.isComplete( ) );
    }

    // --- helpers

    private List<OpenApiOperation> operations( )
    {
        return OpenApiReader.read( _spec, "/platform/agent/api" ).stream( ).filter( o -> !"HEAD".equals( o.getMethod( ) ) )
                .filter( o -> !o.getPath( ).contains( "ports" ) ).collect( Collectors.toList( ) );
    }

    private List<ResourceProposal> translate( final List<String> warnings )
    {
        return _service.translate( OpenApiReader.read( _spec, "/platform/agent/api" ), _api, _environment, BACKEND, new HashSet<>( ), warnings );
    }

    private Resource configured( final String name, final String verbs, final String matcher, final String path, final String rewriteValue,
            final String rewriteTarget, final Plan plan )
    {
        final Resource resource = new Resource( );
        resource.setApi( _api );
        resource.setEnvironement( _environment );
        resource.setName( name );
        resource.setVerbsAsString( verbs );
        resource.setMatcherType( matcher );
        resource.setPath( path );
        final ResourceRewriteUrl rule = new ResourceRewriteUrl( );
        rule.setType( ResourceRewriteUrlTypeEnum.REPLACE_PREFIX );
        rule.setValue( rewriteValue );
        rule.setTarget( rewriteTarget );
        resource.setRewriteUrl( rule );
        resource.setPlan( plan );
        return resource;
    }

    private static Resource withPlan( final Resource resource, final Plan plan )
    {
        resource.setPlan( plan );
        return resource;
    }

    private static Plan plan( final String uuid, final String template )
    {
        final Plan plan = new Plan( );
        plan.setUuid( uuid );
        plan.setClientHttpTemplate( template );
        plan.setAvailableEnvironments( new ArrayList<>( List.of( "DEV" ) ) );
        return plan;
    }

    private static OperationResult result( final Analysis analysis, final String key )
    {
        return analysis.getResults( ).stream( ).filter( r -> r.getOperation( ).getKey( ).equals( key ) ).findFirst( ).get( );
    }

    private static List<String> keys( final List<OpenApiOperation> operations )
    {
        return operations.stream( ).map( OpenApiOperation::getKey ).collect( Collectors.toList( ) );
    }

    private static String describe( final Analysis analysis )
    {
        return analysis.getResults( ).stream( ).map( r -> r.getOperation( ).getKey( ) + "=" + r.getStatus( ) ).collect( Collectors.joining( ", " ) )
                + " unused=" + analysis.getUnused( ).stream( ).map( Resource::getName ).collect( Collectors.toList( ) );
    }
}
