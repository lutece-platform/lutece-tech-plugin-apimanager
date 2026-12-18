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

import fr.paris.lutece.plugins.apimanager.business.api.Api;
import fr.paris.lutece.plugins.apimanager.business.environement.Environement;
import fr.paris.lutece.plugins.apimanager.business.plan.Plan;
import fr.paris.lutece.plugins.apimanager.business.resource.Resource;
import fr.paris.lutece.plugins.apimanager.business.resource.ResourceRewriteUrl;
import fr.paris.lutece.plugins.apimanager.business.resource.ResourceRewriteUrlTypeEnum;
import fr.paris.lutece.plugins.apimanager.business.resource.ResourceVerbEnum;
import fr.paris.lutece.plugins.apimanager.service.RouteOrderService;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Import of an OpenAPI document: the spec of the API is the reference, the configuration follows from it (doc 10 of the APIM spec).
 * <ul>
 * <li>{@link #translate}: one resource per operation, EXACT without path parameter, otherwise REGEX built from the schema of each
 * parameter and ended by $ (the gateway searches the expression without anchoring; the start is held by /api/version/);</li>
 * <li>{@link #groupVerbs}, {@link #groupUnderPrefix}: the groupings the administrator chooses;</li>
 * <li>{@link #analyze}: for each operation, the resource of the configuration that serves it, with the rules of the gateway.</li>
 * </ul>
 * Pure computation: nothing is read from or written to the database here.
 */
public final class OpenApiImportService
{
    /** A path parameter of a template, with the optional JAX-RS expression swagger may leave: {name} or {name: regex} */
    static final Pattern PARAMETER = Pattern.compile( "\\{([^}:]+)(?::([^}]*))?\\}" );

    /** Plan templates of the client HTTP configuration (see Plan#getClientHttpTemplate) */
    public static final String TEMPLATE_SSE = "SSE";
    public static final String TEMPLATE_REST = "API REST";

    private static final String UUID_REGEX = "[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}";
    private static final String SPECIAL = ".^$*+?()[]{}|\\";
    private static final int MAX_NAME = 90;

    private static final OpenApiImportService INSTANCE = new OpenApiImportService( );

    private OpenApiImportService( )
    {
    }

    /**
     * @return the instance of the service
     */
    public static OpenApiImportService getInstance( )
    {
        return INSTANCE;
    }

    /**
     * One resource per operation of the spec.
     *
     * @param operations
     *            the operations to import
     * @param api
     *            the API
     * @param environment
     *            the environment
     * @param strBackendBasePath
     *            the backend path of the operations, ending with / (see OpenApiReader#getBackendBasePath)
     * @param takenNames
     *            the resource names already used in the environment: the new names are made unique, and added to it
     * @param warnings
     *            receives the warnings of the import (operation skipped, parameter not described)
     * @return the proposals, in the order of the operations
     */
    public List<ResourceProposal> translate( final List<OpenApiOperation> operations, final Api api, final Environement environment,
            final String strBackendBasePath, final Set<String> takenNames, final List<String> warnings )
    {
        final List<ResourceProposal> proposals = new ArrayList<>( );
        for ( final OpenApiOperation operation : operations )
        {
            final ResourceVerbEnum verb = verb( operation.getMethod( ) );
            if ( verb == null )
            {
                warnings.add( operation.getKey( ) + " : method not supported by the APIM, operation skipped" );
                continue;
            }
            final String literal = literalPrefix( operation.getPath( ) );
            final Resource resource = newResource( api, environment, uniqueName( operation, takenNames ), EnumSet.of( verb ) );
            if ( operation.getPath( ).equals( literal ) )
            {
                resource.setMatcherType( RouteOrderService.MATCHER_EXACT );
                resource.setPath( strip( operation.getPath( ) ) );
            }
            else
            {
                resource.setMatcherType( RouteOrderService.MATCHER_REGEX );
                resource.setPath( strip( regex( operation, warnings ) ) + "$" );
            }
            resource.setRewriteUrl( rewrite( strip( literal ), strBackendBasePath ) );
            proposals.add( new ResourceProposal( resource, List.of( operation ), operation.isSse( ) ) );
        }
        return proposals;
    }

    /**
     * Groups the proposals that differ only by their method: same matcher, same nature (SSE or not), into one resource with several
     * methods. The name of the first proposal is kept.
     *
     * @param proposals
     *            the proposals
     * @return the grouped proposals, in the order of the first of each group
     */
    public List<ResourceProposal> groupVerbs( final List<ResourceProposal> proposals )
    {
        final Map<String, List<ResourceProposal>> groups = new LinkedHashMap<>( );
        for ( final ResourceProposal proposal : proposals )
        {
            final Resource r = proposal.getResource( );
            groups.computeIfAbsent( r.getMatcherType( ) + " " + r.getPath( ) + " " + proposal.isSse( ), k -> new ArrayList<>( ) ).add( proposal );
        }
        return groups.values( ).stream( ).map( group -> group.size( ) == 1 ? group.get( 0 ) : merge( group, group.get( 0 ).getResource( ) ) )
                .collect( Collectors.toList( ) );
    }

    /**
     * Replaces the proposals under a path prefix by one route REGEX {@code prefix(/.*)?$}: the operations of the spec under the prefix,
     * and any path added there later (decision of 18/12/2026). The SSE proposals stay separate routes, more specific, that the route
     * order places before the prefix.
     *
     * @param proposals
     *            the proposals
     * @param strPrefix
     *            the prefix, relative to the API (ex. common or /v1/memory_stores)
     * @param strBackendBasePath
     *            the backend path of the operations, ending with /
     * @return the proposals, the group in place of the first proposal it takes; unchanged if it takes none
     */
    public List<ResourceProposal> groupUnderPrefix( final List<ResourceProposal> proposals, final String strPrefix, final String strBackendBasePath )
    {
        final String prefix = strip( Objects.toString( strPrefix, "" ).trim( ) ).replaceAll( "/+$", "" );
        if ( prefix.isEmpty( ) )
        {
            return proposals;
        }
        final List<ResourceProposal> taken = proposals.stream( ).filter( p -> !p.isSse( ) && p.getOperations( ).stream( ).allMatch( o -> isUnder( o, prefix ) ) )
                .collect( Collectors.toList( ) );
        if ( taken.isEmpty( ) )
        {
            return proposals;
        }
        final Resource first = taken.get( 0 ).getResource( );
        final Resource group = newResource( first.getApi( ), first.getEnvironement( ), first.getName( ), EnumSet.noneOf( ResourceVerbEnum.class ) );
        group.setMatcherType( RouteOrderService.MATCHER_REGEX );
        group.setPath( literal( prefix ) + "(/.*)?$" );
        group.setRewriteUrl( rewrite( prefix, strBackendBasePath ) );
        final ResourceProposal merged = merge( taken, group );
        final List<ResourceProposal> result = new ArrayList<>( );
        for ( final ResourceProposal proposal : proposals )
        {
            if ( proposal == taken.get( 0 ) )
            {
                result.add( merged );
            }
            else if ( !taken.contains( proposal ) )
            {
                result.add( proposal );
            }
        }
        return result;
    }

    /**
     * For each operation of the spec, the resource of the configuration that serves it, with the rules of the gateway: the first route,
     * in priority order, whose path and method match a request built from the operation; then its rewritten path compared with the
     * backend path of the operation, and the nature of its plan (SSE or not) compared with the operation.
     *
     * @param operations
     *            the operations of the spec
     * @param resources
     *            the resources of the configuration for the API and the environment (saved or proposed), with their API and plan
     * @param api
     *            the API
     * @param strBackendBasePath
     *            the backend path of the operations, ending with /
     * @return the analysis
     */
    public Analysis analyze( final List<OpenApiOperation> operations, final Collection<Resource> resources, final Api api, final String strBackendBasePath )
    {
        final RouteOrderService order = RouteOrderService.getInstance( );
        final List<Resource> ordered = resources.stream( )
                .sorted( Comparator.comparingInt( order::getPriority ).thenComparing( r -> Objects.toString( r.getName( ), "" ) ) )
                .collect( Collectors.toList( ) );
        final List<OperationResult> results = new ArrayList<>( );
        final Set<Resource> used = Collections.newSetFromMap( new java.util.IdentityHashMap<>( ) );
        for ( final OpenApiOperation operation : operations )
        {
            final String concrete = GatewayRoutes.samplePath( operation.getPath( ), operation.getPathParameters( ) );
            final String publicPath = GatewayRoutes.normalize( GatewayRoutes.getApiPrefix( api ) + concrete );
            final String backendPath = GatewayRoutes.normalize( strBackendBasePath + concrete );
            final List<Resource> pathMatches = ordered.stream( ).filter( r -> GatewayRoutes.pathMatches( r, publicPath ) ).collect( Collectors.toList( ) );
            final List<Resource> matches = pathMatches.stream( ).filter( r -> GatewayRoutes.methodMatches( r, operation.getMethod( ) ) )
                    .collect( Collectors.toList( ) );
            if ( matches.isEmpty( ) )
            {
                results.add( new OperationResult( operation, pathMatches.isEmpty( ) ? Status.NOT_SERVED : Status.MISSING_VERB,
                        pathMatches.isEmpty( ) ? null : pathMatches.get( 0 ), List.of( ), publicPath, backendPath, null ) );
                continue;
            }
            final Resource winner = matches.get( 0 );
            used.add( winner );
            final String sent = GatewayRoutes.rewrite( winner, publicPath );
            final Status status;
            if ( sent == null )
            {
                status = Status.UNKNOWN_REWRITE;
            }
            else if ( !sent.equals( backendPath ) )
            {
                status = Status.WRONG_BACKEND;
            }
            else if ( operation.isSse( ) != isSsePlan( winner.getPlan( ) ) && winner.getPlan( ) != null )
            {
                status = Status.OTHER_POLICY;
            }
            else
            {
                status = Status.SERVED;
            }
            results.add( new OperationResult( operation, status, winner, matches.subList( 1, matches.size( ) ), publicPath, backendPath, sent ) );
        }
        final List<Resource> unused = ordered.stream( ).filter( r -> !used.contains( r ) ).collect( Collectors.toList( ) );
        return new Analysis( results, unused );
    }

    /**
     * The plans that suit an operation: plans available on the environment whose client HTTP template matches its nature.
     *
     * @param plans
     *            the plans
     * @param environment
     *            the environment
     * @param bSse
     *            true for a server-sent event operation
     * @return the candidates
     */
    public List<Plan> candidatePlans( final Collection<Plan> plans, final Environement environment, final boolean bSse )
    {
        return plans.stream( ).filter( plan -> plan.getAvailableEnvironments( ) == null || plan.getAvailableEnvironments( ).isEmpty( )
                || plan.getAvailableEnvironments( ).contains( environment.getName( ) ) )
                .filter( plan -> ( bSse ? TEMPLATE_SSE : TEMPLATE_REST ).equals( plan.getClientHttpTemplate( ) ) ).collect( Collectors.toList( ) );
    }

    /**
     * @param plan
     *            a plan, may be null
     * @return true if its client HTTP template is the SSE one
     */
    public static boolean isSsePlan( final Plan plan )
    {
        return plan != null && TEMPLATE_SSE.equals( plan.getClientHttpTemplate( ) );
    }

    // --- translation

    private static ResourceVerbEnum verb( final String strMethod )
    {
        try
        {
            return ResourceVerbEnum.valueOf( strMethod.toUpperCase( Locale.ROOT ) );
        }
        catch( final IllegalArgumentException e )
        {
            return null;
        }
    }

    /** the literal start of a path template: up to its first parameter */
    static String literalPrefix( final String strPath )
    {
        final int index = strPath.indexOf( '{' );
        return index < 0 ? strPath : strPath.substring( 0, index );
    }

    private static String regex( final OpenApiOperation operation, final List<String> warnings )
    {
        final String path = operation.getPath( );
        final Matcher matcher = PARAMETER.matcher( path );
        final StringBuilder out = new StringBuilder( );
        int position = 0;
        while ( matcher.find( ) )
        {
            out.append( literal( path.substring( position, matcher.start( ) ) ) );
            final String name = matcher.group( 1 ).trim( );
            final Map<String, Object> schema = operation.getPathParameters( ).get( name );
            if ( schema == null )
            {
                out.append( ".*" );
                warnings.add( operation.getKey( ) + " : path parameter {" + name + "} not described in the spec, accepted as is (.*)" );
            }
            else
            {
                out.append( parameterRegex( schema ) );
            }
            position = matcher.end( );
        }
        out.append( literal( path.substring( position ) ) );
        return out.toString( );
    }

    private static String parameterRegex( final Map<String, Object> schema )
    {
        final Object pattern = schema.get( "pattern" );
        if ( pattern != null )
        {
            return "(" + pattern.toString( ).replaceAll( "^\\^", "" ).replaceAll( "\\$$", "" ) + ")";
        }
        final Object values = schema.get( "enum" );
        if ( values instanceof Collection && !( (Collection<?>) values ).isEmpty( ) )
        {
            return "(" + ( (Collection<?>) values ).stream( ).map( v -> literal( String.valueOf( v ) ) ).collect( Collectors.joining( "|" ) ) + ")";
        }
        if ( "integer".equals( schema.get( "type" ) ) )
        {
            return "[0-9]+";
        }
        if ( "uuid".equals( schema.get( "format" ) ) )
        {
            return UUID_REGEX;
        }
        return "[^/]+";
    }

    /** escapes the characters of a regular expression only, so that the literal stays readable (required-inputs) */
    static String literal( final String strText )
    {
        final StringBuilder out = new StringBuilder( );
        for ( final char c : strText.toCharArray( ) )
        {
            if ( SPECIAL.indexOf( c ) >= 0 )
            {
                out.append( '\\' );
            }
            out.append( c );
        }
        return out.toString( );
    }

    private static ResourceRewriteUrl rewrite( final String strLiteral, final String strBackendBasePath )
    {
        final ResourceRewriteUrl rule = new ResourceRewriteUrl( );
        rule.setType( ResourceRewriteUrlTypeEnum.REPLACE_PREFIX );
        rule.setValue( strLiteral );
        rule.setTarget( GatewayRoutes.normalize( strBackendBasePath + strLiteral ) );
        return rule;
    }

    private static Resource newResource( final Api api, final Environement environment, final String strName, final Set<ResourceVerbEnum> verbs )
    {
        final Resource resource = new Resource( );
        resource.setApi( api );
        resource.setEnvironement( environment );
        resource.setName( strName );
        resource.setVerbs( verbs );
        resource.setStatus( "" );
        resource.setTraceEnabled( false );
        resource.setHeaderMatchings( new ArrayList<>( ) );
        resource.setInstances( new ArrayList<>( ) );
        return resource;
    }

    private static ResourceProposal merge( final List<ResourceProposal> group, final Resource target )
    {
        final EnumSet<ResourceVerbEnum> verbs = EnumSet.noneOf( ResourceVerbEnum.class );
        group.forEach( p -> verbs.addAll( p.getResource( ).getVerbs( ) ) );
        target.setVerbs( verbs );
        final List<OpenApiOperation> operations = group.stream( ).flatMap( p -> p.getOperations( ).stream( ) ).collect( Collectors.toList( ) );
        return new ResourceProposal( target, operations, group.get( 0 ).isSse( ) );
    }

    private static boolean isUnder( final OpenApiOperation operation, final String strPrefix )
    {
        final String path = strip( operation.getPath( ) );
        return path.equals( strPrefix ) || path.startsWith( strPrefix + "/" );
    }

    private static String uniqueName( final OpenApiOperation operation, final Set<String> takenNames )
    {
        final String source = operation.getOperationId( ) != null && !operation.getOperationId( ).isBlank( ) ? operation.getOperationId( )
                : operation.getMethod( ) + operation.getPath( );
        String base = source.replaceAll( "([a-z0-9])([A-Z])", "$1-$2" ).toLowerCase( Locale.ROOT ).replaceAll( "[^a-z0-9]+", "-" )
                .replaceAll( "^-+|-+$", "" );
        base = base.isEmpty( ) ? "operation" : base.substring( 0, Math.min( base.length( ), MAX_NAME ) );
        String name = base;
        for ( int i = 2; takenNames.contains( name ); i++ )
        {
            name = base + "-" + i;
        }
        takenNames.add( name );
        return name;
    }

    private static String strip( final String strPath )
    {
        return strPath.startsWith( "/" ) ? strPath.substring( 1 ) : strPath;
    }

    // --- results

    /** What the configuration does with an operation of the spec */
    public enum Status
    {
        /** served by a route that sends it to its backend path, with a plan of its nature */
        SERVED,
        /** a route takes its path, but not its method */
        MISSING_VERB,
        /** served, but by a route whose plan is not of its nature (SSE operation on a REST plan, or the reverse) */
        OTHER_POLICY,
        /** no route takes it */
        NOT_SERVED,
        /** served, but sent to another backend path */
        WRONG_BACKEND,
        /** served by a route whose rewriting cannot be computed here (REGEX rule on the full URL, invalid expression) */
        UNKNOWN_REWRITE
    }

    /** A resource proposed by the import, with the operations it serves */
    public static final class ResourceProposal
    {
        private final Resource _resource;
        private final List<OpenApiOperation> _operations;
        private final boolean _bSse;

        ResourceProposal( final Resource resource, final List<OpenApiOperation> operations, final boolean bSse )
        {
            _resource = resource;
            _operations = Collections.unmodifiableList( operations );
            _bSse = bSse;
        }

        public Resource getResource( )
        {
            return _resource;
        }

        public List<OpenApiOperation> getOperations( )
        {
            return _operations;
        }

        public boolean isSse( )
        {
            return _bSse;
        }
    }

    /** The resource that serves an operation */
    public static final class OperationResult
    {
        private final OpenApiOperation _operation;
        private final Status _status;
        private final Resource _resource;
        private final List<Resource> _others;
        private final String _strPublicPath;
        private final String _strBackendPath;
        private final String _strSentPath;

        OperationResult( final OpenApiOperation operation, final Status status, final Resource resource, final List<Resource> others,
                final String strPublicPath, final String strBackendPath, final String strSentPath )
        {
            _operation = operation;
            _status = status;
            _resource = resource;
            _others = others;
            _strPublicPath = strPublicPath;
            _strBackendPath = strBackendPath;
            _strSentPath = strSentPath;
        }

        public OpenApiOperation getOperation( )
        {
            return _operation;
        }

        public Status getStatus( )
        {
            return _status;
        }

        /**
         * @return the route that serves the operation; for MISSING_VERB, the route that takes its path; null for NOT_SERVED
         */
        public Resource getResource( )
        {
            return _resource;
        }

        /**
         * @return the other routes that also match, tested after
         */
        public List<Resource> getOthers( )
        {
            return _others;
        }

        public String getPublicPath( )
        {
            return _strPublicPath;
        }

        public String getBackendPath( )
        {
            return _strBackendPath;
        }

        public String getSentPath( )
        {
            return _strSentPath;
        }
    }

    /** The result of {@link OpenApiImportService#analyze} */
    public static final class Analysis
    {
        private final List<OperationResult> _results;
        private final List<Resource> _unused;

        Analysis( final List<OperationResult> results, final List<Resource> unused )
        {
            _results = Collections.unmodifiableList( results );
            _unused = Collections.unmodifiableList( unused );
        }

        public List<OperationResult> getResults( )
        {
            return _results;
        }

        /**
         * @return the resources that serve no operation of the spec
         */
        public List<Resource> getUnused( )
        {
            return _unused;
        }

        /**
         * @param status
         *            a status
         * @return the operations with this status
         */
        public List<OperationResult> get( final Status status )
        {
            return _results.stream( ).filter( r -> r.getStatus( ) == status ).collect( Collectors.toList( ) );
        }

        /**
         * @return true if every operation is served by one route only, as the spec says, and every route serves an operation
         */
        public boolean isComplete( )
        {
            return _unused.isEmpty( ) && _results.stream( ).allMatch( r -> r.getStatus( ) == Status.SERVED );
        }
    }
}
