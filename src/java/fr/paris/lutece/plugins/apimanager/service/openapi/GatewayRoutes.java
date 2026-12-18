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
import fr.paris.lutece.plugins.apimanager.business.resource.Resource;
import fr.paris.lutece.plugins.apimanager.business.resource.ResourceRewriteUrl;
import fr.paris.lutece.plugins.apimanager.service.RouteOrderService;

import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * What the gateway (Meecrogate 3.1.9) does with the route generated for a resource: whether a request matches it, and the path sent
 * to the backend. Same rules as the gateway: EXACT and STARTS_WITH on the path, REGEX searched without anchoring
 * (Pattern.asPredicate), the method among the methods of the resource, the query string never part of the path; REPLACE_PREFIX
 * rewriting when the path starts with the value, REGEX_PATH when the expression matches the whole path.
 */
public final class GatewayRoutes
{
    /** Value used for a UUID path parameter when a request is simulated */
    public static final String SAMPLE_UUID = "123e4567-e89b-12d3-a456-426614174000";

    private GatewayRoutes( )
    {
    }

    /**
     * @param api
     *            the API
     * @return the public prefix of its routes: /path/version/
     */
    public static String getApiPrefix( final Api api )
    {
        return normalize( "/" + Objects.toString( api.getPath( ), "" ) + "/" + Objects.toString( api.getVersion( ), "" ) + "/" );
    }

    /**
     * @param resource
     *            a resource with its API
     * @return the value of the path matcher of its route, as generated
     */
    public static String getMatcherValue( final Resource resource )
    {
        return normalize( "/" + RouteOrderService.getInstance( ).getRoutePath( resource ) );
    }

    /**
     * Whether the path matcher of the route of a resource takes a request path.
     *
     * @param resource
     *            the resource, with its API
     * @param strPath
     *            the request path, without query string
     * @return true if the path matches; false for an invalid expression
     */
    public static boolean pathMatches( final Resource resource, final String strPath )
    {
        final String value = getMatcherValue( resource );
        final String type = Objects.toString( resource.getMatcherType( ), "" );
        switch( type )
        {
            case RouteOrderService.MATCHER_EXACT:
                return strPath.equals( value );
            case RouteOrderService.MATCHER_STARTS_WITH:
                return strPath.startsWith( value );
            case RouteOrderService.MATCHER_REGEX:
                try
                {
                    return Pattern.compile( value ).matcher( strPath ).find( );
                }
                catch( final PatternSyntaxException e )
                {
                    return false;
                }
            default:
                return false;
        }
    }

    /**
     * @param resource
     *            the resource
     * @param strMethod
     *            the request method
     * @return true if the route accepts the method (a resource without methods accepts any)
     */
    public static boolean methodMatches( final Resource resource, final String strMethod )
    {
        return resource.getVerbs( ).isEmpty( ) || resource.hasVerb( strMethod );
    }

    /**
     * The path sent to the backend once the rewrite rule of the resource is applied, as the generator writes it and the gateway runs it.
     *
     * @param resource
     *            the resource, with its API
     * @param strPath
     *            the request path
     * @return the rewritten path; the request path if there is no rule or the rule does not apply; null if it cannot be computed
     *         (REGEX rule on the full URL, invalid expression)
     */
    public static String rewrite( final Resource resource, final String strPath )
    {
        final ResourceRewriteUrl rule = resource.getRewriteUrl( );
        if ( rule == null || rule.getType( ) == null )
        {
            return strPath;
        }
        // the generator writes the value after the prefix of the API, the target as is
        final String value = normalize( getApiPrefix( resource.getApi( ) ) + Objects.toString( rule.getValue( ), "" ) );
        final String target = Objects.toString( rule.getTarget( ), "" );
        switch( rule.getType( ) )
        {
            case REPLACE_PREFIX:
                return value.equals( target ) || !strPath.startsWith( value ) ? strPath : target + strPath.substring( value.length( ) );
            case REGEX_PATH:
                try
                {
                    final Matcher matcher = Pattern.compile( value ).matcher( strPath );
                    return matcher.matches( ) ? matcher.replaceFirst( target ) : strPath;
                }
                catch( final PatternSyntaxException | IndexOutOfBoundsException e )
                {
                    return null;
                }
            default:
                return null;
        }
    }

    /**
     * A concrete path for a path template, with a value for each parameter that its schema accepts.
     *
     * @param strTemplate
     *            the path template (ex. /message/{message_id}/feedback)
     * @param mapParameters
     *            the schema of each declared parameter
     * @return the path (ex. /message/42/feedback)
     */
    public static String samplePath( final String strTemplate, final Map<String, Map<String, Object>> mapParameters )
    {
        final Matcher matcher = OpenApiImportService.PARAMETER.matcher( strTemplate );
        final StringBuilder out = new StringBuilder( );
        while ( matcher.find( ) )
        {
            final String name = matcher.group( 1 ).trim( );
            final Map<String, Object> schema = mapParameters.get( name );
            matcher.appendReplacement( out, Matcher.quoteReplacement( schema == null ? "/a/b" : sampleValue( schema ) ) );
        }
        matcher.appendTail( out );
        return out.toString( );
    }

    private static String sampleValue( final Map<String, Object> schema )
    {
        final Object enumValues = schema.get( "enum" );
        if ( enumValues instanceof Iterable && ( (Iterable<?>) enumValues ).iterator( ).hasNext( ) )
        {
            return String.valueOf( ( (Iterable<?>) enumValues ).iterator( ).next( ) );
        }
        if ( "integer".equals( schema.get( "type" ) ) || "number".equals( schema.get( "type" ) ) )
        {
            return "42";
        }
        if ( schema.get( "pattern" ) != null )
        {
            // first usual value the pattern of the spec accepts
            try
            {
                final Pattern pattern = Pattern.compile( schema.get( "pattern" ).toString( ) );
                for ( final String candidate : new String [ ] { SAMPLE_UUID, "42", "abc" } )
                {
                    if ( pattern.matcher( candidate ).find( ) )
                    {
                        return candidate;
                    }
                }
            }
            catch( final PatternSyntaxException e )
            {
                return "abc";
            }
            return "abc";
        }
        return "uuid".equals( schema.get( "format" ) ) ? SAMPLE_UUID : "abc";
    }

    static String normalize( final String strPath )
    {
        return strPath.replaceAll( "/{2,}", "/" );
    }
}
